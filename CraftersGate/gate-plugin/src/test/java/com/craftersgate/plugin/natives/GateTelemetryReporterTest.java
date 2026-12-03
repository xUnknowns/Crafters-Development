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
    void formatsAcceptedStatusAndPublicListing() {
        String json = "{"
                + "\"enabled\":true,"
                + "\"worker_reachable\":true,"
                + "\"code\":\"ACCEPTED\","
                + "\"message\":\"Your server name has been accepted and will appear in the public rankings.\","
                + "\"share_server_name\":true,"
                + "\"display_name\":\"MiNetwork\","
                + "\"installation_type\":\"Network\","
                + "\"pulse_processed\":true,"
                + "\"uptime_added_minutes\":5,"
                + "\"suppressed_repeats\":0"
                + "}";

        GateTelemetryReporter.TelemetryView view = GateTelemetryReporter.parseView(json);
        List<String> lines = GateTelemetryReporter.formatStatusLines(view);

        assertTrue(view.workerReachable());
        assertEquals("ACCEPTED", view.code());
        assertTrue(lines.contains("Worker status: Connected"));
        assertTrue(lines.contains("Public listing: Accepted"));
        assertTrue(lines.contains("Public name: MiNetwork"));
        assertTrue(lines.contains("Installation type: Network"));
        assertTrue(lines.contains("Uptime added: 5 minutes"));
    }

    @Test
    void formatsInvalidDisplayNameRejectionWithReasonAndAction() {
        String json = "{"
                + "\"enabled\":true,"
                + "\"worker_reachable\":true,"
                + "\"code\":\"INVALID_DISPLAY_NAME\","
                + "\"field\":\"display_name\","
                + "\"message\":\"The display name contains a URL or domain address.\","
                + "\"action\":\"Update telemetry.display-name in config.yml and try again.\""
                + "}";

        GateTelemetryReporter.TelemetryView view = GateTelemetryReporter.parseView(json);
        List<String> lines = GateTelemetryReporter.formatStatusLines(view);

        assertTrue(lines.contains("The Worker rejected the public server name."));
        assertTrue(lines.contains("The display name contains a URL or domain address."));
        assertTrue(lines.contains("Update telemetry.display-name in config.yml and try again."));
        assertTrue(lines.contains("The invalid name was not stored or published."));
    }

    @Test
    void classifiesUnreachableWorkerAndDuplicateNoticeLevels() {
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
                List.of("[Telemetry] The Worker could not be reached. Telemetry will retry later."),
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
        List<String> lines = GateTelemetryReporter.formatStatusLines(disabled);

        assertFalse(disabled.enabled());
        assertTrue(lines.contains("Worker status: Disabled"));
        assertTrue(lines.contains("Telemetry: Disabled"));
        assertEquals(List.of("telemetry"), GateTelemetryReporter.tabComplete(new String[] {"tel"}));
        assertEquals(
                List.of("status", "validate"),
                GateTelemetryReporter.tabComplete(new String[] {"telemetry", ""}));
        assertEquals(
                List.of("validate"),
                GateTelemetryReporter.tabComplete(new String[] {"telemetry", "val"}));
    }
}
