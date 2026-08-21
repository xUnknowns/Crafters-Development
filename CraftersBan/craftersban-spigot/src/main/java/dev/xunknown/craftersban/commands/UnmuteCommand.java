package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRepository;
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
        if (args.length < 1) {
            sender.sendMessage(messageManager.get("errors.usage-unmute"));
            return true;
        }

        if (!sender.hasPermission("craftersban.unmute")) {
            sender.sendMessage(messageManager.get("errors.no-permission"));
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
                    sender.sendMessage(messageManager.get("errors.player-not-found", "%craftersban_player%", targetArg));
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
            sender.sendMessage(messageManager.get("errors.not-muted", "%craftersban_player%", targetArg));
            return true;
        }

        try {
            punishmentRepository.deactivate(activeMute.getId(), getStaffUUID(sender), sender.getName());
        } catch (Exception exception) {
            sender.sendMessage(messageManager.get("errors.database-error"));
            plugin.getLogger().severe("Error disabling mute: " + exception.getMessage());
            return true;
        }


        Player target = Bukkit.getPlayer(activeMute.getUuid());
        if (target != null && target.isOnline()) {
            target.sendMessage(messageManager.get("unmute.player-notify"));
        }

        sender.sendMessage(messageManager.get("unmute.executor", "%craftersban_player%", activeMute.getName()));
        String staffMessage = messageManager.get(
            "unmute.staff-notify",
            "%craftersban_player%", activeMute.getName(),
            "%craftersban_staff%", sender.getName(),
            "%craftersban_server%", activeMute.getServer(),
            "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
        );
        String broadcastMessage = messageManager.get("unmute.broadcast", "%craftersban_player%", activeMute.getName());
        Bukkit.broadcast(plugin.getMessageManager().parseComponent(broadcastMessage));
        plugin.syncPunishmentRemoved(activeMute, broadcastMessage, staffMessage, "craftersban.notify", sender);

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("craftersban.notify")) {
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

