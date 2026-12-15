package com.craftersgate.proxy.bungee;

import com.craftersgate.plugin.natives.GateTelemetryConfig;
import com.craftersgate.plugin.natives.GateTelemetryReporter;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.TabExecutor;

import java.nio.file.Path;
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
        Path dataDir = plugin.getDataFolder().toPath();
        ClassLoader loader = plugin.getClass().getClassLoader();
        GateTelemetryConfig.MessageTemplates messages =
                GateTelemetryReporter.loadCommandMessages(dataDir, loader);

        if (!sender.hasPermission(GateTelemetryReporter.PERMISSION)) {
            sender.sendMessage(TextComponent.fromLegacy(
                    GateTelemetryReporter.formatSingleMessage(messages.noPermission(), messages)));
            return;
        }

        if (args.length < 2 || !"telemetry".equalsIgnoreCase(args[0])) {
            sendLines(sender, GateTelemetryReporter.formatHelpLines(messages));
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if ("status".equals(sub)) {
            GateTelemetryReporter.TelemetryView status = GateTelemetryReporter.currentStatus();
            sendLines(sender, GateTelemetryReporter.formatCommandLines(status, messages));
            return;
        }
        if ("validate".equals(sub)) {
            sender.sendMessage(TextComponent.fromLegacy(
                    GateTelemetryReporter.formatSingleMessage(messages.validating(), messages)));
            plugin.getProxy().getScheduler().runAsync(plugin, () -> {
                GateTelemetryReporter.TelemetryView verdict = GateTelemetryReporter.validateNow(
                        dataDir, loader, CraftersGateBungee.VERSION);
                GateTelemetryConfig.MessageTemplates latest =
                        GateTelemetryReporter.loadCommandMessages(dataDir, loader);
                sendLines(sender, GateTelemetryReporter.formatCommandLines(verdict, latest));
            });
            return;
        }
        sendLines(sender, GateTelemetryReporter.formatHelpLines(messages));
    }

    @Override
    public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
        return sender.hasPermission(GateTelemetryReporter.PERMISSION)
                ? GateTelemetryReporter.tabComplete(args)
                : Collections.emptyList();
    }

    private static void sendLines(CommandSender sender, List<String> lines) {
        for (String line : lines) {
            sender.sendMessage(TextComponent.fromLegacy(line));
        }
    }
}
