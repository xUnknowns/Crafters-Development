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

public class UnmuteCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final PunishmentRepository punishmentRepository;


    
    @Inject
    public UnmuteCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.unmute")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-unmute");
            return true;
        }

        String targetArg = args[0];
        boolean isIp = targetArg.matches(
            "^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$"
        );

        Punishment activeMute;
        if (isIp) {
            activeMute = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.MUTE);
            if (activeMute == null) {
                activeMute = punishmentRepository.getActivePunishmentByIp(targetArg, PunishmentType.IP_MUTE);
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
                    return true;
                }
                targetUUID = data.getUuid();
            }

            activeMute = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.MUTE);
            if (activeMute == null) {
                activeMute = punishmentRepository.getActivePunishment(targetUUID, PunishmentType.IP_MUTE);
            }
        }

        if (activeMute == null) {
            messageManager.sendComponent(sender, "errors.not-muted", "%craftersban_player%", targetArg);
            return true;
        }

        int unmuteId;
        try {
            unmuteId = punishmentRepository.deactivateWithCounter(
                    activeMute.getId(), getStaffUUID(sender), sender.getName());
        } catch (Exception exception) {
            messageManager.sendComponent(sender, "errors.database-error");
            plugin.getLogger().severe("Error disabling mute: " + exception.getMessage());
            return true;
        }


        Player target = Bukkit.getPlayer(activeMute.getUuid());
        if (target != null && target.isOnline()) {
            messageManager.sendComponent(target, "unmute.player-notify");
        }

        String idStr = String.valueOf(unmuteId);
        messageManager.sendComponent(sender, "unmute.executor",
            "%craftersban_player%", activeMute.getName(),
            "%craftersban_id%", idStr
        );
        Component staffMessage = messageManager.getComponent(
            "unmute.staff-notify",
            "%craftersban_player%", activeMute.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_server%", activeMute.getServer(),
            "%craftersban_id%", idStr,
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );
        messageManager.broadcastLocal(
            "unmute.broadcast",
            false,
            "%craftersban_player%", activeMute.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_id%", idStr,
            "%craftersban_server%", activeMute.getServer()
        );
        String broadcastMessage = messageManager.buildProxyBroadcast(
            "unmute.proxy-broadcast",
            false,
            "%craftersban_player%", activeMute.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_id%", idStr,
            "%craftersban_server%", activeMute.getServer()
        );
        plugin.syncPunishmentRemoved(activeMute, broadcastMessage, staffMessage, "craftersban.notify", sender);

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


