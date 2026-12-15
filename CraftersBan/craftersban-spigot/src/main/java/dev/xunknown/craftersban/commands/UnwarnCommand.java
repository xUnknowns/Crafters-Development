package dev.xunknown.craftersban.commands;
import net.kyori.adventure.text.Component;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class UnwarnCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public UnwarnCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.unwarn", "craftersban.removewarn")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-unwarn");
            return true;
        }

        String targetName = args[0];
        Player targetOnline = Bukkit.getPlayerExact(targetName);
        UUID targetUUID;
        String actualTargetName = targetName;

        if (targetOnline != null) {
            targetUUID = targetOnline.getUniqueId();
            actualTargetName = targetOnline.getName();
        } else {
            PlayerData data = punishmentRepository.getPlayerData(targetName);
            if (data == null) {
                data = plugin.getUuidFetcher().fetch(targetName);
            }
            if (data == null) {
                messageManager.sendComponent(sender, "errors.player-not-found", "%craftersban_player%", targetName);
                return true;
            }
            targetUUID = data.getUuid();
            actualTargetName = data.getName();
        }

        Punishment warn;
        if (args.length >= 2 && args[1].matches("\\d+")) {
            int warnId = Integer.parseInt(args[1]);
            warn = punishmentRepository.getPunishmentById(warnId);
            if (warn == null) {
                messageManager.sendComponent(sender, "errors.warn-not-found", "%craftersban_id%", String.valueOf(warnId));
                return true;
            }
            if (!warn.getUuid().equals(targetUUID)) {
                messageManager.sendComponent(sender, 
                    "errors.warn-not-belongs",
                    "%craftersban_id%", String.valueOf(warnId),
                    "%craftersban_player%", actualTargetName
                );
                return true;
            }
            if (!warn.isActive()) {
                messageManager.sendComponent(sender, "errors.warn-already-removed");
                return true;
            }
        } else {
            warn = punishmentRepository.getMostRecentActiveWarn(targetUUID);
            if (warn == null) {
                messageManager.sendComponent(sender, "errors.not-warned", "%craftersban_player%", actualTargetName);
                return true;
            }
        }

        int unwarnId;
        try {
            unwarnId = punishmentRepository.deactivateWithCounter(
                    warn.getId(), getStaffUUID(sender), sender.getName());
        } catch (Exception exception) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error disabling warning: " + exception.getMessage());
            return true;
        }

        messageManager.sendComponent(sender, 
            "unwarn.executor",
            "%craftersban_player%", actualTargetName,
            "%craftersban_id%", String.valueOf(unwarnId)
        );
        Component staffMessage = messageManager.getComponent(
            "unwarn.staff-notify",
            "%craftersban_player%", actualTargetName,
            "%craftersban_id%", String.valueOf(unwarnId),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_server%", warn.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );
        plugin.syncPunishmentRemoved(warn, null, staffMessage, "craftersban.notify", sender);

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.notify")) {
                if (online.equals(sender)) {
                    continue;
                }
                online.sendMessage(staffMessage);
            }
        }

        return true;
    }

    private UUID getStaffUUID(CommandSender sender) {
        if (sender instanceof Player) {
            return ((Player) sender).getUniqueId();
        }
        return UUID.fromString("00000000-0000-0000-0000-000000000000");
    }
}


