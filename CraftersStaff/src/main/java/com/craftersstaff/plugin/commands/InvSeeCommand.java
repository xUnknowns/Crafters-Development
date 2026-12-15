package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.managers.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class InvSeeCommand implements CommandExecutor {

    private final ConfigManager configManager;

    public InvSeeCommand(ConfigManager configManager) {
        this.configManager = configManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(configManager.getMessage("general.menu-player-only",
                    "&cThat command opens a menu, so only a player can run it."));
            return true;
        }

        Player player = (Player) sender;

        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.invsee")) {
            player.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        if (args.length < 1) {
            player.sendMessage(configManager.getMessage("commands.invsee.usage"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            player.sendMessage(configManager.getMessage("general.player-not-found"));
            return true;
        }

        player.openInventory(target.getInventory());
        // Message removed as requested
        
        return true;
    }
}
