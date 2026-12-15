package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
import com.craftersstaff.plugin.managers.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;

/**
 * {@code /freezerchat <player> <message>}.
 *
 * <p>The command parses arguments and hands the rest to the core. Whether the target is frozen and
 * whether the sender is the staff member who froze them is the core's call, and so are both error
 * messages; the command itself no longer holds a copy of that rule.</p>
 */
public class FreezerChatCommand implements CommandExecutor {

    private final CraftersStaffPlugin plugin;
    private final ConfigManager configManager;

    public FreezerChatCommand(CraftersStaffPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(configManager.getMessage("general.must-be-player"));
            return true;
        }

        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.freezerchat")) {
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

        StaffGate gate = plugin.getStaffGate();
        if (gate == null) {
            return true;
        }

        String message = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
        gate.dispatch(StaffEnvelopes.freezeChat(
                player.getUniqueId(),
                gate.flags(player),
                target.getUniqueId(),
                target.getName(),
                message,
                player.getName()));
        return true;
    }
}
