package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.managers.StaffManager;
import com.craftersstaff.plugin.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

public class FreezeCommand implements CommandExecutor {

    private final Plugin plugin;
    private final ConfigManager configManager;
    private final StaffManager staffManager;

    public FreezeCommand(Plugin plugin, ConfigManager configManager, StaffManager staffManager) {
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

        // Prevent self-freeze
        if (sender instanceof Player && target.equals(sender)) {
            sender.sendMessage(configManager.getMessage("general.self-action-error"));
            return true;
        }

        // If there are additional arguments, send a message to the frozen player
        if (args.length > 1) {
            if (!staffManager.isFrozen(target)) {
                sender.sendMessage(configManager.getMessage("freeze.not-frozen").replace("%craftersstaff_target%", target.getName()));
                return true;
            }

            // Build the message
            StringBuilder messageBuilder = new StringBuilder();
            for (int i = 1; i < args.length; i++) {
                if (i > 1) messageBuilder.append(" ");
                messageBuilder.append(args[i]);
            }
            String message = messageBuilder.toString();

            // Send formatted message to both
            String format = configManager.getMessage("freeze.chat-format");
            String formatted = format
                    .replace("%craftersstaff_staff%", sender.getName())
                    .replace("%craftersstaff_message%", message);
            String colored = ColorUtils.translate(formatted);

            sender.sendMessage(colored);
            target.sendMessage(colored);
            return true;
        }

        // Check if already frozen
        if (staffManager.isFrozen(target)) {
            sender.sendMessage(configManager.getMessage("freeze.already-frozen").replace("%craftersstaff_target%", target.getName()));
            return true;
        }

        // Freeze the player
        staffManager.setFrozen(target, true, sender.getName());
        sender.sendMessage(configManager.getMessage("freeze.frozen").replace("%craftersstaff_target%", target.getName()));

        sendStaffNotification(true, sender, target);

        // The console has no id, so its audit lines are filed under the nil uuid.
        java.util.UUID actorId = sender instanceof Player
                ? ((Player) sender).getUniqueId()
                : new java.util.UUID(0L, 0L);
        String actorName = sender.getName();

        CraftersStaffPlugin craftersStaff = (CraftersStaffPlugin) plugin;
        craftersStaff.getRecords().logAction(actorId, actorName, "FREEZE", "Frozen " + target.getName());

        return true;
    }

    private void sendStaffNotification(boolean frozen, CommandSender sender, Player target) {
        boolean enabled = configManager.getConfig("config").getBoolean("features.freeze.staff-notifications.enabled", true);
        boolean alertStaff = configManager.getConfig("config").getBoolean("features.freeze.staff-notifications.alert-staff", true);
        if (!enabled || !alertStaff) {
            return;
        }

        String serverName = configManager.getConfig("config").getString("settings.server-name", "");
        CraftersStaffPlugin craftersStaff = (CraftersStaffPlugin) plugin;

        // Local notification (current server)
        String localKey = frozen ? "features.freeze.staff-notify-freeze" : "features.freeze.staff-notify-unfreeze";
        String localTemplate = configManager.getMessage(localKey);
        if (localTemplate != null && !localTemplate.startsWith("Message not found")) {
            String localMsg = ColorUtils.translate(localTemplate
                    .replace("%player_name%", target.getName())
                    .replace("%craftersstaff_staff%", sender.getName())
                    .replace("%craftersstaff_server%", serverName));
            craftersStaff.broadcastStaffMessage("craftersstaff.use", localMsg, false);
        }

        // Network notification (other servers via proxy)
        if (craftersStaff.getStaffNetworkMessageListener() != null) {
            String networkKey = frozen ? "features.freeze.staff-notify-freeze-network" : "features.freeze.staff-notify-unfreeze-network";
            String networkTemplate = configManager.getMessage(networkKey);
            if (networkTemplate != null && !networkTemplate.startsWith("Message not found")) {
                String networkMsg = ColorUtils.translate(networkTemplate
                        .replace("%player_name%", target.getName())
                        .replace("%craftersstaff_staff%", sender.getName())
                        .replace("%craftersstaff_server%", serverName));
                craftersStaff.getStaffNetworkMessageListener().sendStaffBroadcast("craftersstaff.use", networkMsg, false);
            }
        }
    }
}
