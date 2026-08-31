package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.CraftersBanAPI;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.utils.DurationParser;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class RollbackCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public RollbackCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("craftersban.rollback")) {
            sender.sendMessage(plugin.getMessageManager().get("errors.no-permission"));
            return true;
        }

        if (args.length < 2) {
            sender.sendMessage(plugin.getMessageManager().get("errors.usage-rollback"));
            return true;
        }

        String staffName = args[0];
        String durationStr = args[1];
        long duration = DurationParser.parse(durationStr);

        if (duration == -1L || duration == -2L) {
            sender.sendMessage(plugin.getMessageManager().get("errors.invalid-duration", "%craftersban_duration%", durationStr));
            return true;
        }

        long since = System.currentTimeMillis() - duration;

        sender.sendMessage(plugin.getMessageManager().get("rollback.searching", "%craftersban_staff%", staffName));

        CompletableFuture.runAsync(() -> {
            UUID staffUuid = null;
            Player onlineStaff = Bukkit.getPlayer(staffName);
            if (onlineStaff != null) {
                staffUuid = onlineStaff.getUniqueId();
            } else {
                PlayerData data = plugin.getPunishmentRepository().getPlayerData(staffName);
                if (data != null) {
                    staffUuid = data.getUuid();
                } else if (staffName.equalsIgnoreCase("CONSOLE")) {
                    staffUuid = UUID.fromString("00000000-0000-0000-0000-000000000000");
                }
            }

            if (staffUuid == null) {
                sender.sendMessage(plugin.getMessageManager().get("errors.player-not-found", "%craftersban_player%", staffName));
                return;
            }

            List<Punishment> recentPunishments = punishmentRepository.getPunishmentsByStaff(staffUuid, 1000);
            recentPunishments = recentPunishments.stream()
                    .filter(p -> p.getStart() >= since)
                    .collect(java.util.stream.Collectors.toList());
            
            int revertedCount = 0;
            org.bukkit.plugin.RegisteredServiceProvider<CraftersBanAPI> rsp = Bukkit.getServicesManager().getRegistration(CraftersBanAPI.class);
            if (rsp == null) {
                plugin.getLogger().severe("CraftersBanAPI is not registered! Cannot perform rollback.");
                return;
            }
            CraftersBanAPI api = rsp.getProvider();
            
            UUID revokerUuid = sender instanceof Player ? ((Player) sender).getUniqueId() : null;
            String revokerName = sender.getName();

            for (Punishment p : recentPunishments) {
                if (p.isActive()) {
                    // Esperar cada revocación secuencialmente para no ahogar la base de datos si hay miles
                    api.revokeActivePunishment(p.getUuid(), p.getType(), revokerUuid, revokerName).join();
                    revertedCount++;
                }
            }

            final int finalCount = revertedCount;
            Bukkit.getScheduler().runTask(plugin, () -> {
                sender.sendMessage(plugin.getMessageManager().get("rollback.complete", "%craftersban_count%", String.valueOf(finalCount), "%craftersban_staff%", staffName));
            });
        });

        return true;
    }
}

