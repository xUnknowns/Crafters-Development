package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class StaffChatCommand implements CommandExecutor {

    private final CraftersStaffPlugin plugin;

    public StaffChatCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.must-be-player"));
            return true;
        }

        Player player = (Player) sender;
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.chat")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return true;
        }

        if (args.length > 0) {
            // Send message directly
            String msg = String.join(" ", args);
            plugin.getStaffManager().sendStaffChatMessage(player, msg);
            return true;
        }

        plugin.getStaffManager().toggleStaffChat(player);
        return true;
    }
}