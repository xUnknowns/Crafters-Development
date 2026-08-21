package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.menus.SanctionLogsMenu;
import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import dev.xunknown.craftersban.utils.UUIDFetcher;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class SanctionLogsCommand implements CommandExecutor {

    private final CraftersBan plugin;


    
    @Inject
    public SanctionLogsCommand(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            plugin.getMessageManager().send(sender, "errors.console-only");
            return true;
        }

        if (!sender.hasPermission("craftersban.logs.gui")) {
            plugin.getMessageManager().send(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(plugin.getMessageManager().get("errors.usage-sanctionlogs"));
            return true;
        }

        Player player = (Player) sender;
        String targetName = args[0];

        CompletableFuture.runAsync(() -> {
            Player targetOnline = Bukkit.getPlayerExact(targetName);
            UUID targetUuid = null;

            if (targetOnline != null) {
                targetUuid = targetOnline.getUniqueId();
            } else {
                targetUuid = UUIDFetcher.getUUID(targetName);
                if (targetUuid == null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        plugin.getMessageManager().send(sender, "errors.player-not-found", "%craftersban_player%", targetName);
                    });
                    return;
                }
            }

            int page = 1;
            int limit = 28;
            List<Punishment> history = plugin.getPunishmentRepository().getPlayerHistory(targetUuid, page, limit);
            int total = plugin.getPunishmentRepository().countPlayerHistory(targetUuid);

            final UUID finalUuid = targetUuid;
            Bukkit.getScheduler().runTask(plugin, () -> {
                SanctionLogsMenu menu = new SanctionLogsMenu(plugin, finalUuid, targetName, page, history, total);
                player.openInventory(menu.getInventory());
            });
        });

        return true;
    }
}

