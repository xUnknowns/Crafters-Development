package com.craftersgate.proxy.bungee;

import com.craftersgate.plugin.natives.GateTelemetryReporter;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.TabExecutor;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Administrative {@code /crafters telemetry <status|validate>} command adapter on BungeeCord.
 */
final class GateBungeeCommand extends Command implements TabExecutor {

    private final CraftersGateBungee plugin;

    GateBungeeCommand(CraftersGateBungee plugin) {
        super("crafters", GateTelemetryReporter.PERMISSION);
        this.plugin = plugin;
    }

    @Override
    public void execute(CommandSender sender, String[] args) {
        if (args.length < 2 || !"telemetry".equalsIgnoreCase(args[0])) {
            sendLines(sender, GateTelemetryReporter.helpLines());
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if ("status".equals(sub)) {
            sendLines(sender, GateTelemetryReporter.formatStatusLines(
                    GateTelemetryReporter.currentStatus()));
            return;
        }
        if ("validate".equals(sub)) {
            sender.sendMessage(new TextComponent(
                    "Validating telemetry configuration with Crafters Development Worker..."));
            ClassLoader loader = plugin.getClass().getClassLoader();
            plugin.getProxy().getScheduler().runAsync(plugin, () -> {
                GateTelemetryReporter.TelemetryView verdict = GateTelemetryReporter.validateNow(
                        plugin.getDataFolder().toPath(), loader, CraftersGateBungee.VERSION);
                sendLines(sender, GateTelemetryReporter.formatStatusLines(verdict));
            });
            return;
        }
        sendLines(sender, GateTelemetryReporter.helpLines());
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        return sender.hasPermission(GateTelemetryReporter.PERMISSION)
                ? GateTelemetryReporter.tabComplete(args)
                : Collections.emptyList();
    }

    private static void sendLines(CommandSender sender, List<String> lines) {
        for (String line : lines) {
            sender.sendMessage(new TextComponent(line));
        }
    }
}
