package com.craftersgate.proxy.velocity;

import com.craftersgate.plugin.natives.GateTelemetryConfig;
import com.craftersgate.plugin.natives.GateTelemetryReporter;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Administrative {@code /crafters telemetry <status|validate>} command adapter on Velocity.
 */
final class GateVelocityCommand implements SimpleCommand {

    private static final LegacyComponentSerializer SECTION_SERIALIZER =
            LegacyComponentSerializer.builder()
                    .hexColors()
                    .useUnusualXRepeatedCharacterHexFormat()
                    .character('\u00a7')
                    .build();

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
        ClassLoader loader = plugin.getClass().getClassLoader();
        GateTelemetryConfig.MessageTemplates messages =
                GateTelemetryReporter.loadCommandMessages(dataDirectory, loader);

        if (!hasPermission(invocation)) {
            source.sendMessage(SECTION_SERIALIZER.deserialize(
                    GateTelemetryReporter.formatSingleMessage(messages.noPermission(), messages)));
            return;
        }

        if (args.length < 2 || !"telemetry".equalsIgnoreCase(args[0])) {
            sendLines(source, GateTelemetryReporter.formatHelpLines(messages));
            return;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        if ("status".equals(sub)) {
            GateTelemetryReporter.TelemetryView status = GateTelemetryReporter.currentStatus();
            sendLines(source, GateTelemetryReporter.formatCommandLines(status, messages));
            return;
        }
        if ("validate".equals(sub)) {
            source.sendMessage(SECTION_SERIALIZER.deserialize(
                    GateTelemetryReporter.formatSingleMessage(messages.validating(), messages)));
            server.getScheduler().buildTask(plugin, () -> {
                GateTelemetryReporter.TelemetryView verdict = GateTelemetryReporter.validateNow(
                        dataDirectory, loader, CraftersGateVelocity.VERSION);
                GateTelemetryConfig.MessageTemplates latest =
                        GateTelemetryReporter.loadCommandMessages(dataDirectory, loader);
                sendLines(source, GateTelemetryReporter.formatCommandLines(verdict, latest));
            }).schedule();
            return;
        }
        sendLines(source, GateTelemetryReporter.formatHelpLines(messages));
    }

    @Override
    public List<String> suggest(Invocation invocation) {
        return hasPermission(invocation)
                ? GateTelemetryReporter.tabComplete(invocation.arguments())
                : Collections.emptyList();
    }

    private static void sendLines(CommandSource source, List<String> lines) {
        for (String line : lines) {
            source.sendMessage(SECTION_SERIALIZER.deserialize(line));
        }
    }
}
