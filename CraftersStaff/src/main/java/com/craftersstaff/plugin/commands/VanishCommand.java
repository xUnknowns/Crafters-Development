package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class VanishCommand implements CommandExecutor {

    private final CraftersStaffPlugin plugin;

    public VanishCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.must-be-player"));
            return true;
        }

        Player player = (Player) sender;

        if (!player.hasPermission("craftersstaff.vanish")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return true;
        }

        boolean newState = !plugin.getStaffManager().isVanished(player);
        plugin.getStaffManager().setVanished(player, newState);

        String actorUuid = player.getUniqueId().toString();
        String actorName = player.getName();
        String action = newState ? "VANISH_ON" : "VANISH_OFF";
        String details = newState ? "Enabled vanish" : "Disabled vanish";
        plugin.getDatabaseManager().logAction(actorUuid, actorName, action, details);

        return true;
    }
}
