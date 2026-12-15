package com.craftersgate.plugin;

import com.craftersgate.plugin.natives.GateTelemetryConfig;
import com.craftersgate.plugin.natives.GateTelemetryReporter;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.nio.file.Path;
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
        Path dataDir = plugin.getDataFolder().toPath();
        ClassLoader loader = plugin.getClass().getClassLoader();
        GateTelemetryConfig.MessageTemplates messages =
                GateTelemetryReporter.loadCommandMessages(dataDir, loader);

        if (!hasAccess(sender)) {
            sender.sendMessage(GateTelemetryReporter.formatSingleMessage(
                    messages.noPermission(), messages));
            return true;
        }
        if (args.length < 2 || !"telemetry".equalsIgnoreCase(args[0])) {
            sendLines(sender, GateTelemetryReporter.formatHelpLines(messages));
            return true;
        }

        String sub = args[1].toLowerCase(Locale.ROOT);
        if ("status".equals(sub)) {
            GateTelemetryReporter.TelemetryView status = GateTelemetryReporter.currentStatus();
            sendLines(sender, GateTelemetryReporter.formatCommandLines(status, messages));
            return true;
        }
        if ("validate".equals(sub)) {
            sender.sendMessage(GateTelemetryReporter.formatSingleMessage(
                    messages.validating(), messages));
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                GateTelemetryReporter.TelemetryView verdict = GateTelemetryReporter.validateNow(
                        dataDir, loader, CraftersGatePlugin.VERSION);
                GateTelemetryConfig.MessageTemplates latest =
                        GateTelemetryReporter.loadCommandMessages(dataDir, loader);
                List<String> lines = GateTelemetryReporter.formatCommandLines(verdict, latest);
                if (plugin.isEnabled()) {
                    Bukkit.getScheduler().runTask(plugin, () -> sendLines(sender, lines));
                }
            });
            return true;
        }

        sendLines(sender, GateTelemetryReporter.formatHelpLines(messages));
        return true;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender, Command command, String alias, String[] args) {
        return hasAccess(sender)
                ? GateTelemetryReporter.tabComplete(args)
                : Collections.emptyList();
    }

    private static boolean hasAccess(CommandSender sender) {
        return !(sender instanceof Player)
                || sender.isOp()
                || sender.hasPermission(GateTelemetryReporter.PERMISSION);
    }

    private static void sendLines(CommandSender sender, List<String> lines) {
        for (String line : lines) {
            sender.sendMessage(line);
        }
    }
}
