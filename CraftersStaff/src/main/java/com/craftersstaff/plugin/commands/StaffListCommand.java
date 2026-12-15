package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.StaffMenuBuilder;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

public class StaffListCommand implements CommandExecutor {

    private final CraftersStaffPlugin plugin;
    private final StaffMenuBuilder menuBuilder;

    public StaffListCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.menuBuilder = new StaffMenuBuilder(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.menu-player-only",
                    "&cThat command opens a menu, so only a player can run it."));
            return true;
        }

        Player player = (Player) sender;

        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.list")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return true;
        }

        // Check if player wants "all players" or just staff
        // If we want a separate command, we can add logic here or new command.
        // User asked: "crear un menu de la lista de todos los jugadores"
        // Maybe /stafflist all ?
        if (args.length > 0 && args[0].equalsIgnoreCase("all")) {
             player.openInventory(menuBuilder.createPlayerListMenu());
        } else {
             player.openInventory(menuBuilder.createStaffListMenu());
        }
        
        return true;
    }
}