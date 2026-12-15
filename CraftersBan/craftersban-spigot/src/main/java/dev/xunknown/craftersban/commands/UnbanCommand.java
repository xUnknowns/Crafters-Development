package dev.xunknown.craftersban.commands;
import net.kyori.adventure.text.Component;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.PlayerData;

import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class UnbanCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public UnbanCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.unban")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-unban");
            return true;
        }

        String targetArg = args[0];
        boolean isIp = targetArg.matches(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
        );

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            Punishment activeBan = null;
            if (isIp) {
                activeBan = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.BAN);
                if (activeBan == null) {
                    activeBan = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.IP_BAN);
                }
            } else {
                Player targetOnline = Bukkit.getPlayerExact(targetArg);
                UUID targetUUID;

                if (targetOnline != null) {
                    targetUUID = targetOnline.getUniqueId();
                } else {
                    PlayerData data = punishmentRepository.getPlayerData(targetArg);
                    if (data == null) {
                        data = plugin.getUuidFetcher().fetch(targetArg);
                    }
                    if (data == null) {
                        messageManager.sendComponent(sender, "errors.player-not-found", "%craftersban_player%", targetArg);
                        return;
                    }
                    targetUUID = data.getUuid();
                }

                activeBan = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.BAN);
                if (activeBan == null) {
                    activeBan = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.IP_BAN);
                }
            }

            if (activeBan == null) {
                messageManager.sendComponent(sender, "errors.not-banned", "%craftersban_player%", targetArg);
                return;
            }

            final int unbanId;
            try {
                unbanId = punishmentRepository.deactivateWithCounter(
                        activeBan.getId(), getStaffUUID(sender), sender.getName());
            } catch (Exception exception) {
                messageManager.sendComponent(sender, "errors.database-error");
                plugin.getLogger().severe("Error disabling ban: " + exception.getMessage());
                return;
            }

            final Punishment finalBan = activeBan;

            Bukkit.getScheduler().runTask(plugin, () -> {
                String idStr = String.valueOf(unbanId);
                messageManager.sendComponent(sender, "unban.executor",
                    "%craftersban_player%", finalBan.getName(),
                    "%craftersban_id%", idStr
                );
                Component staffMessage = messageManager.getComponent(
                    "unban.staff-notify",
                    "%craftersban_player%", finalBan.getName(),
                    "%craftersban_staff%", sender.getName(),
                    "%craftersban_server%", finalBan.getServer(),
                    "%craftersban_id%", idStr,
                    "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
                );
                messageManager.broadcastLocal(
                    "unban.broadcast",
                    false,
                    "%craftersban_player%", finalBan.getName(),
                    "%craftersban_staff%", sender.getName(),
                    "%craftersban_id%", idStr,
                    "%craftersban_server%", finalBan.getServer()
                );
                String broadcastMessage = messageManager.buildProxyBroadcast(
                    "unban.proxy-broadcast",
                    false,
                    "%craftersban_player%", finalBan.getName(),
                    "%craftersban_staff%", sender.getName(),
                    "%craftersban_id%", idStr,
                    "%craftersban_server%", finalBan.getServer()
                );
                plugin.syncPunishmentRemoved(finalBan, broadcastMessage, staffMessage, "craftersban.notify", sender);

                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.notify")) {
                        if (online.equals(sender)) {
                            continue;
                        }
                        online.sendMessage(staffMessage);
                    }
                }
            });
        });

        return true;
    }

    private UUID getStaffUUID(CommandSender sender) {
        if (sender instanceof Player) {
            return ((Player) sender).getUniqueId();
        }
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }
}


