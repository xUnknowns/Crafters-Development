package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.managers.MessageManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class LastUuidCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;

    @Inject
    public LastUuidCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("craftersban.lastuuid") && !sender.hasPermission("craftersban.admin")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-lastuuid");
            return true;
        }

        String targetName = args[0];
        Player online = Bukkit.getPlayerExact(targetName);
        if (online != null) {
            messageManager.sendComponent(sender, "lastuuid.result",
                "%craftersban_player%", online.getName(),
                "%craftersban_uuid%", online.getUniqueId().toString());
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            PlayerData data = plugin.getPunishmentRepository().getPlayerData(targetName);
            if (data == null && plugin.getUuidFetcher() != null) {
                data = plugin.getUuidFetcher().fetch(targetName);
            }
            PlayerData resolved = data;
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (resolved == null || resolved.getUuid() == null) {
                    messageManager.sendComponent(sender, "lastuuid.not-found",
                        "%craftersban_player%", targetName);
                } else {
                    messageManager.sendComponent(sender, "lastuuid.result",
                        "%craftersban_player%", resolved.getName() != null ? resolved.getName() : targetName,
                        "%craftersban_uuid%", resolved.getUuid().toString());
                }
            });
        });
        return true;
    }
}

