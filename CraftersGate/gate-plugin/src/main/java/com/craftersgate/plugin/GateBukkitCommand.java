package com.craftersgate.plugin;

import com.craftersgate.plugin.natives.GateTelemetryReporter;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Administrative {@code /crafters telemetry <status|validate>} command adapter on Bukkit/Paper.
 */
final class GateBukkitCommand implements CommandExecutor, TabCompleter {

    private final CraftersGatePlugin plugin;

    GateBukkitCommand(CraftersGatePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(GateTelemetryReporter.PERMISSION)) {
            sender.sendMessage("You do not have permission to manage CraftersGate telemetry.");
            return true;
        }
        if (args.length < 2 || !"telemetry".equalsIgnoreCase(args[0])) {
            sendLines(sender, GateTelemetryReporter.helpLines());
            return true;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if ("status".equals(sub)) {
            sendLines(sender, GateTelemetryReporter.formatStatusLines(
                    GateTelemetryReporter.currentStatus()));
            return true;
        }
        if ("validate".equals(sub)) {
            sender.sendMessage("Validating telemetry configuration with Crafters Development Worker...");
            ClassLoader loader = plugin.getClass().getClassLoader();
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                GateTelemetryReporter.TelemetryView verdict = GateTelemetryReporter.validateNow(
                        plugin.getDataFolder().toPath(), loader, CraftersGatePlugin.VERSION);
                List<String> lines = GateTelemetryReporter.formatStatusLines(verdict);
                if (plugin.isEnabled()) {
                    Bukkit.getScheduler().runTask(plugin, () -> sendLines(sender, lines));
                }
            });
            return true;
        }
        sendLines(sender, GateTelemetryReporter.helpLines());
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String alias, String[] args) {
        return sender.hasPermission(GateTelemetryReporter.PERMISSION)
                ? GateTelemetryReporter.tabComplete(args)
                : Collections.emptyList();
    }

    private static void sendLines(CommandSender sender, List<String> lines) {
        for (String line : lines) {
            sender.sendMessage(line);
        }
    }
}
