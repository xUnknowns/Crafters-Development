package com.craftersgate.plugin.natives;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("CraftersGate telemetry reporter")
final class GateTelemetryReporterTest {

    @Test
    void parsesNestedRegionServerAddressAndEditableCommandMessages() {
        List<String> yaml = List.of(
                "telemetry:",
                "  enabled: true",
                "  interval-minutes: 5",
                "  share-server-name: true",
                "  display-name: \"Crafters Development\"",
                "  type-name: \"Network\"",
                "  region:",
                "    enabled: true",
                "    code: \"CL\"",
                "  server-address:",
                "    enabled: true",
                "    address: \"play.crafters.net:25565\"",
                "  messages:",
                "    prefix: \"&#34d399[CraftersGate] &7>> &r\"",
                "    accepted:",
                "      - \"{prefix}<green>Servidor conectado ({public_name})\""
        );

        GateTelemetryConfig.Settings settings = GateTelemetryConfig.parseSettings(
                yaml, "11111111-2222-4333-8444-555555555555");

        assertTrue(settings.regionEnabled());
        assertEquals("CL", settings.regionCode());
        assertTrue(settings.shareServerAddress());
        assertEquals("play.crafters.net:25565", settings.serverAddress());
        assertEquals("&#34d399[CraftersGate] &7>> &r", settings.messages().prefix());
        assertEquals(1, settings.messages().accepted().size());
    }

    @Test
    void formatsEditableCommandStatusWithUniversalColorsAndPrefix() {
        String json = "{"
                + "\"enabled\":true,"
                + "\"worker_reachable\":true,"
                + "\"code\":\"ACCEPTED\","
                + "\"message\":\"Accepted\","
                + "\"share_server_name\":true,"
                + "\"display_name\":\"Crafters Development\","
                + "\"share_server_address\":true,"
                + "\"server_address\":\"play.crafters.net:25565\","
                + "\"server_status\":\"online\","
                + "\"installation_type\":\"Network\","
                + "\"pulse_processed\":true,"
                + "\"uptime_added_minutes\":5"
                + "}";

        GateTelemetryReporter.TelemetryView view = GateTelemetryReporter.parseView(json);
        List<String> lines = GateTelemetryReporter.formatCommandLines(
                view, GateTelemetryConfig.MessageTemplates.defaults());

        assertFalse(lines.isEmpty());
        assertTrue(lines.stream().allMatch(line -> line.contains("CraftersGate")));
        assertTrue(lines.stream().noneMatch(line -> line.contains("Worker")));
        assertTrue(lines.stream().anyMatch(line -> line.contains("play.crafters.net:25565")));
        assertTrue(lines.stream().anyMatch(line -> line.contains("Online")));
    }

    @Test
    void translatesLegacyHexAndTagColors() {
        String translated = GateTelemetryReporter.colorizeLegacy("&#12abef<#ff00aa><green>&lHi");
        assertTrue(translated.contains("\u00a7x\u00a71\u00a72\u00a7a\u00a7b\u00a7e\u00a7f"));
        assertTrue(translated.contains("\u00a7x\u00a7f\u00a7f\u00a70\u00a70\u00a7a\u00a7a"));
        assertTrue(translated.contains("\u00a7a\u00a7lHi"));
    }

    @Test
    void classifiesUnreachableServerAndDuplicateNoticeLevels() {
        List<String> infos = new ArrayList<>();
        List<String> warns = new ArrayList<>();
        List<String> debugs = new ArrayList<>();
        GateTelemetryReporter.LogSink sink = new GateTelemetryReporter.LogSink() {
            @Override
            public void info(String message) {
                infos.add(message);
            }

            @Override
            public void warn(String message) {
                warns.add(message);
            }

            @Override
            public void debug(String message) {
                debugs.add(message);
            }
        };

        GateTelemetryReporter.TelemetryView unreachable = GateTelemetryReporter.parseView(
                "{\"level\":\"warn\",\"enabled\":true,\"worker_reachable\":false,"
                        + "\"code\":\"WORKER_ERROR\",\"message\":\"timeout\"}");
        GateTelemetryReporter.emitNotice(unreachable, sink);
        assertEquals(
                List.of("[Telemetry] The Server could not be reached. Telemetry will retry later."),
                warns);

        GateTelemetryReporter.TelemetryView duplicate = GateTelemetryReporter.parseView(
                "{\"level\":\"debug\",\"enabled\":true,\"worker_reachable\":true,"
                        + "\"code\":\"DUPLICATE_PULSE\",\"uptime_added_minutes\":0}");
        GateTelemetryReporter.emitNotice(duplicate, sink);
        assertTrue(infos.isEmpty());
        assertEquals(
                List.of("Telemetry pulse already processed. No additional uptime was added."),
                debugs);
    }

    @Test
    void handlesTelemetryDisabledAndTabCompletion() {
        GateTelemetryReporter.TelemetryView disabled = GateTelemetryReporter.parseView(
                "{\"enabled\":false,\"worker_reachable\":false,\"code\":\"TELEMETRY_DISABLED\"}");
        List<String> lines = GateTelemetryReporter.formatCommandLines(
                disabled, GateTelemetryConfig.MessageTemplates.defaults());

        assertFalse(disabled.enabled());
        assertTrue(lines.stream().noneMatch(line -> line.contains("Worker")));
        assertEquals(List.of("telemetry"), GateTelemetryReporter.tabComplete(new String[] {"tel"}));
        assertEquals(
                List.of("status", "validate"),
                GateTelemetryReporter.tabComplete(new String[] {"telemetry", ""}));
    }
}
