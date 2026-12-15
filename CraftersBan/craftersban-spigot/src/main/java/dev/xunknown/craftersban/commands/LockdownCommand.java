package dev.xunknown.craftersban.commands;
import net.kyori.adventure.text.Component;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;

import dev.xunknown.craftersban.managers.LockdownManager;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.Arrays;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class LockdownCommand implements CommandExecutor {
    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final LockdownManager lockdownManager;

    
    @Inject
    public LockdownCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.lockdownManager = plugin.getLockdownManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.lockdown")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        String serverName = plugin.getConfigManager().getServerName();
        boolean currentlyLocked = lockdownManager.isServerLocked(serverName);
        String staffName = sender.getName();

        boolean enabling;
        if (args.length == 0) {
            enabling = !currentlyLocked;
        } else {
            switch (args[0].toLowerCase()) {
                case "on":
                    enabling = true;
                    break;
                case "off":
                    enabling = false;
                    break;
                default:
                    enabling = !currentlyLocked;
                    break;
            }
        }

        if (enabling == currentlyLocked) {
            sender.sendMessage(enabling
                ? messageManager.getRawString("lockdown.already-enabled")
                : messageManager.getRawString("lockdown.already-disabled"));
            return true;
        }

        if (enabling) {
            String reason = (args.length > 1)
                ? String.join(" ", Arrays.copyOfRange(args, 1, args.length))
                : plugin.getConfigManager().getDefaultReason();

            lockdownManager.lockServer(serverName);
            lockdownManager.setLockdownReason(serverName, reason);
            lockdownManager.setLockdownStaff(serverName, staffName);

            String broadcastMessage = messageManager.getRawString("lockdown.enabled", "%craftersban_reason%", reason, "%craftersban_staff%", staffName);
            Component staffMessage = messageManager.getComponent(
                "lockdown.staff-notify",
                "%craftersban_reason%", reason,
                "%craftersban_staff%", staffName,
                "%craftersban_server%", serverName,
                "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
            );
            Bukkit.broadcast(plugin.getMessageManager().parseComponent(broadcastMessage));
            plugin.syncLockdownToggle(true, reason, sender, broadcastMessage, staffMessage, "craftersban.notify");

            final String kickReason = reason;
            final String finalServerName = serverName;
            Bukkit.getScheduler().runTask(plugin, () -> {
                for (Player online : Bukkit.getOnlinePlayers()) {
                    if (!dev.xunknown.craftersban.utils.CommandPermissions.has(online, "craftersban.lockdown.bypass") && !online.equals(sender)) {
                        dev.xunknown.craftersban.core.models.PunishmentImpl lockdownPunishment = new dev.xunknown.craftersban.core.models.PunishmentImpl();
                        lockdownPunishment.setName(online.getName());
                        lockdownPunishment.setUuid(online.getUniqueId());
                        lockdownPunishment.setStaffName(staffName);
                        lockdownPunishment.setStaffUuid(sender instanceof Player
                            ? ((Player) sender).getUniqueId()
                            : java.util.UUID.fromString("00000000-0000-0000-0000-000000000000"));
                        lockdownPunishment.setReason(kickReason);
                        lockdownPunishment.setServer(finalServerName);
                        lockdownPunishment.setType(PunishmentType.KICK);
                        lockdownPunishment.setStart(System.currentTimeMillis());
                        lockdownPunishment.setEnd(-1L);
                        lockdownPunishment.setDuration(-1L);
                        lockdownPunishment.setActive(true);
                        
                        if (online.isOnline()) {
                            online.kick(messageManager.getKickScreenComponent("lockdown", lockdownPunishment));
                        }
                    }
                }
            });
        } else {
            lockdownManager.unlockServer(serverName);

            String broadcastMessage = messageManager.getRawString("lockdown.disabled", "%craftersban_staff%", staffName);
            Component staffMessage = messageManager.getComponent(
                "lockdown.staff-notify-disabled",
                "%craftersban_staff%", staffName,
                "%craftersban_server%", serverName,
                "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
            );
            Bukkit.broadcast(plugin.getMessageManager().parseComponent(broadcastMessage));
            plugin.syncLockdownToggle(false, "", sender, broadcastMessage, staffMessage, "craftersban.notify");
        }

        return true;
    }
}


