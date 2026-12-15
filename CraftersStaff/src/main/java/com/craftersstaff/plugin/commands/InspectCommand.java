package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class InspectCommand implements CommandExecutor {

    private final CraftersStaffPlugin plugin;

    public InspectCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.menu-player-only",
                    "&cThat command opens a menu, so only a player can run it."));
            return true;
        }

        Player player = (Player) sender;

        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.inspect")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(plugin.getConfigManager().getMessage("commands.invsee.usage"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.player-not-found"));
            return true;
        }

        if (target.equals(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.self-action-error"));
            return true;
        }

        player.openInventory(new com.craftersstaff.plugin.utils.StaffMenuBuilder(plugin).createStaffDetailMenu(target));
        return true;
    }
}

