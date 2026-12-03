package com.craftersgate.proxy.velocity;

import com.craftersgate.plugin.natives.GateTelemetryReporter;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.Component;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Administrative {@code /crafters telemetry <status|validate>} command adapter on Velocity.
 */
final class GateVelocityCommand implements SimpleCommand {

    private final CraftersGateVelocity plugin;
    private final ProxyServer server;
    private final Path dataDirectory;

    GateVelocityCommand(CraftersGateVelocity plugin, ProxyServer server, Path dataDirectory) {
        this.plugin = plugin;
        this.server = server;
        this.dataDirectory = dataDirectory;
    }

    @Override
    public boolean hasPermission(Invocation invocation) {
        return invocation.source().hasPermission(GateTelemetryReporter.PERMISSION);
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();
        if (args.length < 2 || !"telemetry".equalsIgnoreCase(args[0])) {
            sendLines(source, GateTelemetryReporter.helpLines());
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if ("status".equals(sub)) {
            sendLines(source, GateTelemetryReporter.formatStatusLines(
                    GateTelemetryReporter.currentStatus()));
            return;
        }
        if ("validate".equals(sub)) {
            source.sendMessage(Component.text(
                    "Validating telemetry configuration with Crafters Development Worker..."));
            ClassLoader loader = plugin.getClass().getClassLoader();
            server.getScheduler().buildTask(plugin, () -> {
                GateTelemetryReporter.TelemetryView verdict = GateTelemetryReporter.validateNow(
                        dataDirectory, loader, CraftersGateVelocity.VERSION);
                sendLines(source, GateTelemetryReporter.formatStatusLines(verdict));
            }).schedule();
            return;
        }
        sendLines(source, GateTelemetryReporter.helpLines());
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        return hasPermission(invocation)
                ? GateTelemetryReporter.tabComplete(invocation.arguments())
                : Collections.emptyList();
    }

    private static void sendLines(CommandSource source, List<String> lines) {
        for (String line : lines) {
            source.sendMessage(Component.text(line));
        }
    }
}
