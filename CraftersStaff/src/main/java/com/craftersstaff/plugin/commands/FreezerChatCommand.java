package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.managers.StaffManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class FreezerChatCommand implements CommandExecutor {

    private final ConfigManager configManager;
    private final StaffManager staffManager;

    public FreezerChatCommand(ConfigManager configManager, StaffManager staffManager) {
        this.configManager = configManager;
        this.staffManager = staffManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(configManager.getMessage("general.must-be-player"));
            return true;
        }

        Player player = (Player) sender;

        if (!player.hasPermission("craftersstaff.freezerchat")) {
            player.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        if (args.length < 2) {
            player.sendMessage(configManager.getMessage("freeze.freezerchat-usage"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[0]);
        if (target == null) {
            player.sendMessage(configManager.getMessage("general.player-not-found"));
            return true;
        }

        if (!staffManager.isFrozen(target)) {
            player.sendMessage(configManager.getMessage("freeze.not-frozen").replace("%craftersstaff_target%", target.getName()));
            return true;
        }

        UUID freezer = staffManager.getFreezer(target);
        if (freezer == null || !freezer.equals(player.getUniqueId())) {
            player.sendMessage(configManager.getMessage("freeze.freezerchat-not-freezer"));
            return true;
        }

        StringBuilder sb = new StringBuilder();
        for (int i = 1; i < args.length; i++) {
            if (i > 1) sb.append(" ");
            sb.append(args[i]);
        }
        String message = sb.toString();

        String format = configManager.getMessage("freeze.chat-format");
        String formatted = format
                .replace("%player_name%", player.getName())
                .replace("%craftersstaff_message%", message);

        String colored = com.craftersstaff.plugin.utils.ColorUtils.translate(formatted);

        player.sendMessage(colored);
        target.sendMessage(colored);

        return true;
    }
}
