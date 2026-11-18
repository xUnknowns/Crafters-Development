package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.managers.StaffManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class UnfreezeCommand implements CommandExecutor {

    private final Plugin plugin;
    private final ConfigManager configManager;
    private final StaffManager staffManager;

    public UnfreezeCommand(Plugin plugin, ConfigManager configManager, StaffManager staffManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.staffManager = staffManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("craftersstaff.freeze")) {
            sender.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        if (args.length == 0) {
            sender.sendMessage(configManager.getMessage("freeze.usage"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            sender.sendMessage(configManager.getMessage("general.player-not-found"));
            return true;
        }

        // Prevent self-unfreeze
        if (sender instanceof Player && target.equals(sender)) {
            sender.sendMessage(configManager.getMessage("general.self-action-error"));
            return true;
        }

        if (!staffManager.isFrozen(target)) {
            sender.sendMessage(configManager.getMessage("freeze.not-frozen").replace("%craftersstaff_target%", target.getName()));
            return true;
        }

        staffManager.setFrozen(target, false, sender.getName());
        sender.sendMessage(configManager.getMessage("freeze.unfrozen").replace("%craftersstaff_target%", target.getName()));

        // Send staff notification
        boolean enabled = configManager.getConfig("config").getBoolean("features.freeze.staff-notifications.enabled", true);
        boolean alertStaff = configManager.getConfig("config").getBoolean("features.freeze.staff-notifications.alert-staff", true);
        if (enabled && alertStaff) {
            String serverName = configManager.getConfig("config").getString("settings.server-name", "");
            CraftersStaffPlugin craftersStaff = (CraftersStaffPlugin) plugin;

            // Local notification
            String localTemplate = configManager.getMessage("freeze.staff-notify-unfreeze");
            if (localTemplate != null && !localTemplate.startsWith("Message not found")) {
                String localMsg = com.craftersstaff.plugin.utils.ColorUtils.translate(localTemplate
                        .replace("%player_name%", target.getName())
                        .replace("%craftersstaff_staff%", sender.getName())
                        .replace("%craftersstaff_server%", serverName));
                craftersStaff.broadcastStaffMessage("craftersstaff.use", localMsg, false);
            }

            // Network notification
            if (craftersStaff.getStaffNetworkMessageListener() != null) {
                String networkTemplate = configManager.getMessage("freeze.staff-notify-unfreeze-network");
                if (networkTemplate != null && !networkTemplate.startsWith("Message not found")) {
                    String networkMsg = com.craftersstaff.plugin.utils.ColorUtils.translate(networkTemplate
                            .replace("%player_name%", target.getName())
                            .replace("%craftersstaff_staff%", sender.getName())
                            .replace("%craftersstaff_server%", serverName));
                    craftersStaff.getStaffNetworkMessageListener().sendStaffBroadcast("craftersstaff.use", networkMsg, false);
                }
            }
        }

        // The console has no id, so its audit lines are filed under the nil uuid.
        java.util.UUID actorId = sender instanceof Player
                ? ((Player) sender).getUniqueId()
                : new java.util.UUID(0L, 0L);
        String actorName = sender.getName();

        CraftersStaffPlugin craftersStaff = (CraftersStaffPlugin) plugin;
        craftersStaff.getRecords().logAction(actorId, actorName, "UNFREEZE", "Unfrozen " + target.getName());

        return true;
    }
}
