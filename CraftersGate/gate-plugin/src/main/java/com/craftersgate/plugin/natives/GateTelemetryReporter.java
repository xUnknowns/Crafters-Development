package com.craftersgate.plugin.natives;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared administrative telemetry presenter and parser used across Paper, BungeeCord and Velocity.
 *
 * <p>Keeps zero server-specific dependencies so all platforms print the same structured Worker
 * verdicts, respect the native core's anti-spam cooldown, and never leak secrets or stack traces.</p>
 */
public final class GateTelemetryReporter {

    public static final String PERMISSION = "craftersgate.telemetry";

    private static final int MAX_DRAIN_PER_TICK = 16;

    public interface LogSink {
        void info(String message);

        void warn(String message);

        void debug(String message);
    }

    public record TelemetryView(
            String level,
            boolean enabled,
            boolean workerReachable,
            String code,
            String field,
            String message,
            String action,
            boolean shareServerName,
            String displayName,
            String installationType,
            boolean pulseProcessed,
            long uptimeAddedMinutes,
            long suppressedRepeats) {
    }

    private GateTelemetryReporter() {
        throw new AssertionError("No instances.");
    }

    /** Re-reads {@code config.yml} and pushes the latest settings to the native core. */
    public static GateTelemetryConfig.Settings reloadAndConfigure(
            Path dataDirectory, ClassLoader loader, String pluginVersion) {
        GateTelemetryConfig.Settings settings = GateTelemetryConfig.load(dataDirectory, loader);
        if (NativeGate.isLoaded()) {
            NativeGate.configureTelemetry(
                    settings.enabled(),
                    settings.intervalMinutes(),
                    settings.installationId(),
                    pluginVersion,
                    settings.typeName(),
                    settings.shareServerName(),
                    settings.shareServerName() ? settings.displayName() : "");
        }
        return settings;
    }

    /** Drains queued anti-spam filtered notices from the native core into the console/admin log. */
    public static void drainPendingNotices(LogSink sink) {
        if (!NativeGate.isLoaded()) {
            return;
        }
        for (int i = 0; i < MAX_DRAIN_PER_TICK; i++) {
            String rawJson = NativeGate.pollTelemetryNotice();
            if (rawJson == null || rawJson.isBlank()) {
                return;
            }
            TelemetryView notice = parseView(rawJson);
            emitNotice(notice, sink);
        }
    }

    /** Reads the current telemetry status snapshot synchronously (no network I/O). */
    public static TelemetryView currentStatus() {
        if (!NativeGate.isLoaded()) {
            return offlineCoreView();
        }
        return parseView(NativeGate.getTelemetryStatus());
    }

    /**
     * Re-reads {@code config.yml}, triggers an immediate Worker validation pulse and returns the
     * resulting verdict. Must run off the server main thread.
     */
    public static TelemetryView validateNow(
            Path dataDirectory, ClassLoader loader, String pluginVersion) {
        reloadAndConfigure(dataDirectory, loader, pluginVersion);
        if (!NativeGate.isLoaded()) {
            return offlineCoreView();
        }
        return parseView(NativeGate.validateTelemetry());
    }

    static void emitNotice(TelemetryView notice, LogSink sink) {
        String level = notice.level();
        if ("debug".equalsIgnoreCase(level)) {
            if ("DUPLICATE_PULSE".equals(notice.code())) {
                sink.debug("Telemetry pulse already processed. No additional uptime was added.");
            } else if ("STALE_PULSE".equals(notice.code())) {
                sink.debug("Stale telemetry pulse ignored by the Worker.");
            } else if ("ACCEPTED".equals(notice.code())) {
                sink.debug("Telemetry pulse accepted without configuration changes (+"
                        + notice.uptimeAddedMinutes() + " min).");
            } else {
                sink.debug(notice.message());
            }
            return;
        }

        if ("warn".equalsIgnoreCase(level)) {
            if ("WORKER_ERROR".equals(notice.code()) && !notice.workerReachable()) {
                sink.warn("[Telemetry] The Worker could not be reached. Telemetry will retry later.");
                return;
            }
            for (String line : formatStatusLines(notice)) {
                sink.warn(line);
            }
            return;
        }

        if ("ACCEPTED".equals(notice.code())) {
            String visibility = notice.shareServerName() && !notice.displayName().isBlank()
                    ? "Public name: " + notice.displayName()
                    : "Public listing: Anonymous (share-server-name: false)";
            sink.info("[Telemetry] Connected (" + visibility
                    + ", type: " + notice.installationType()
                    + ", uptime +" + notice.uptimeAddedMinutes() + " min).");
        } else {
            sink.info("[Telemetry] " + notice.message());
        }
    }

    public static List<String> formatStatusLines(TelemetryView view) {
        List<String> lines = new ArrayList<>();
        String code = view.code();

        if (!view.enabled() && !"INVALID_SIGNATURE".equals(code) && !"CORE_OFFLINE".equals(code)
                || "TELEMETRY_DISABLED".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Worker status: Disabled");
            lines.add("Telemetry: Disabled");
            lines.add("Status: Telemetry is disabled in CraftersGate configuration. No data was sent or stored.");
            return lines;
        }

        if ("CORE_OFFLINE".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Worker status: Unavailable (native core offline)");
            lines.add("Reason: " + view.message());
            return lines;
        }

        if ("INVALID_DISPLAY_NAME".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("The Worker rejected the public server name.");
            lines.add("Reason:");
            lines.add(view.message());
            lines.add("Action:");
            lines.add(view.action().isBlank()
                    ? "Update telemetry.display-name in config.yml and try again."
                    : view.action());
            lines.add("Status:");
            lines.add("The invalid name was not stored or published.");
            appendRepeats(lines, view);
            return lines;
        }

        if ("INVALID_INSTALLATION_TYPE".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("The Worker rejected telemetry.type-name.");
            lines.add("Reason: " + view.message());
            lines.add("Action: " + (view.action().isBlank()
                    ? "Update telemetry.type-name in config.yml and try again."
                    : view.action()));
            appendRepeats(lines, view);
            return lines;
        }

        if ("WORKER_ERROR".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Worker status: Unreachable");
            lines.add("Telemetry: Enabled");
            lines.add("Reason: " + view.message());
            if (!view.action().isBlank()) {
                lines.add("Action: " + view.action());
            }
            lines.add("Status: Local stats and share-server-name were preserved. Telemetry will retry later.");
            appendRepeats(lines, view);
            return lines;
        }

        if ("DUPLICATE_PULSE".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Telemetry pulse already processed.");
            lines.add("No additional uptime was added.");
            return lines;
        }

        if ("STALE_PULSE".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Stale telemetry pulse ignored by the Worker.");
            lines.add("No additional uptime was added.");
            return lines;
        }

        if ("ACCEPTED".equals(code)) {
            boolean publicListed = view.shareServerName() && !view.displayName().isBlank();
            lines.add("CraftersGate Telemetry");
            lines.add("Worker status: Connected");
            lines.add("Telemetry: Enabled");
            lines.add("Public listing: " + (publicListed ? "Accepted" : "Anonymous (share-server-name: false)"));
            lines.add("Public name: " + (publicListed ? view.displayName() : "Anonymous"));
            lines.add("Installation type: " + (view.installationType().isBlank() ? "Network" : view.installationType()));
            lines.add("Last pulse: Accepted");
            lines.add("Uptime added: " + view.uptimeAddedMinutes() + " minutes");
            return lines;
        }

        lines.add("CraftersGate Telemetry");
        lines.add("Worker status: " + (view.workerReachable() ? "Connected" : "Pending"));
        lines.add("Telemetry: " + (view.enabled() ? "Enabled" : "Disabled"));
        lines.add("Code: " + code);
        if (!view.message().isBlank()) {
            lines.add("Reason: " + view.message());
        }
        if (!view.action().isBlank()) {
            lines.add("Action: " + view.action());
        }
        appendRepeats(lines, view);
        return lines;
    }

    public static List<String> helpLines() {
        return List.of(
                "CraftersGate Telemetry commands:",
                "/crafters telemetry status   - Show Worker connectivity, privacy mode and last verdict",
                "/crafters telemetry validate - Reload telemetry config and validate with the Worker now");
    }

    /** Shared tab completion for {@code /crafters telemetry <status|validate>}. */
    public static List<String> tabComplete(String[] args) {
        if (args.length == 0) {
            return List.of("telemetry");
        }
        if (args.length == 1) {
            return filterPrefix(List.of("telemetry"), args[0]);
        }
        if (args.length == 2 && "telemetry".equalsIgnoreCase(args[0])) {
            return filterPrefix(List.of("status", "validate"), args[1]);
        }
        return java.util.Collections.emptyList();
    }

    private static List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix == null ? "" : prefix.toLowerCase(java.util.Locale.ROOT);
        return options.stream().filter(opt -> opt.startsWith(lower)).toList();
    }

    private static void appendRepeats(List<String> lines, TelemetryView view) {
        if (view.suppressedRepeats() > 0) {
            lines.add("Suppressed repeated alerts during cooldown: " + view.suppressedRepeats());
        }
    }

    private static TelemetryView offlineCoreView() {
        return new TelemetryView(
                "warn",
                false,
                false,
                "CORE_OFFLINE",
                "",
                "CraftersGate native core is offline.",
                "Ensure the native library loaded cleanly at startup.",
                false,
                "",
                "Network",
                false,
                0L,
                0L);
    }

    static TelemetryView parseView(String json) {
        Map<String, String> map = parseFlatJson(json);
        return new TelemetryView(
                map.getOrDefault("level", "info"),
                Boolean.parseBoolean(map.getOrDefault("enabled", "true")),
                Boolean.parseBoolean(map.getOrDefault("worker_reachable", "false")),
                map.getOrDefault("code", "PENDING"),
                map.getOrDefault("field", ""),
                map.getOrDefault("message", ""),
                map.getOrDefault("action", ""),
                Boolean.parseBoolean(map.getOrDefault("share_server_name", "false")),
                map.getOrDefault("display_name", ""),
                map.getOrDefault("installation_type", "Network"),
                Boolean.parseBoolean(map.getOrDefault("pulse_processed", "false")),
                parseLong(map.get("uptime_added_minutes")),
                parseLong(map.get("suppressed_repeats")));
    }

    private static long parseLong(String raw) {
        if (raw == null || raw.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(raw.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    /** Minimal zero-dependency parser for flat JSON objects serialized by {@code telemetry.rs}. */
    static Map<String, String> parseFlatJson(String raw) {
        if (raw == null) {
            return Collections.emptyMap();
        }
        String input = raw.trim();
        if (input.length() < 2 || input.charAt(0) != '{') {
            return Collections.emptyMap();
        }
        Map<String, String> out = new LinkedHashMap<>();
        int index = 1;
        int len = input.length();
        while (index < len) {
            index = skipWhitespace(input, index);
            if (index >= len || input.charAt(index) == '}') {
                break;
            }
            if (input.charAt(index) == ',') {
                index++;
                continue;
            }
            if (input.charAt(index) != '"') {
                break;
            }
            ParsedToken keyToken = readJsonString(input, index);
            index = skipWhitespace(input, keyToken.nextIndex());
            if (index >= len || input.charAt(index) != ':') {
                break;
            }
            index = skipWhitespace(input, index + 1);
            if (index >= len) {
                break;
            }
            char c = input.charAt(index);
            if (c == '"') {
                ParsedToken valToken = readJsonString(input, index);
                out.put(keyToken.value(), valToken.value());
                index = valToken.nextIndex();
            } else {
                int start = index;
                while (index < len && input.charAt(index) != ',' && input.charAt(index) != '}') {
                    index++;
                }
                String token = input.substring(start, index).trim();
                if (!"null".equals(token)) {
                    out.put(keyToken.value(), token);
                }
            }
        }
        return out;
    }

    private static int skipWhitespace(String input, int index) {
        while (index < input.length() && Character.isWhitespace(input.charAt(index))) {
            index++;
        }
        return index;
    }

    private static ParsedToken readJsonString(String input, int openQuoteIndex) {
        StringBuilder sb = new StringBuilder();
        int i = openQuoteIndex + 1;
        while (i < input.length()) {
            char ch = input.charAt(i++);
            if (ch == '"') {
                return new ParsedToken(sb.toString(), i);
            }
            if (ch == '\\' && i < input.length()) {
                char esc = input.charAt(i++);
                switch (esc) {
                    case '"', '\\', '/' -> sb.append(esc);
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 <= input.length()) {
                            try {
                                sb.append((char) Integer.parseInt(input.substring(i, i + 4), 16));
                                i += 4;
                            } catch (NumberFormatException ignored) {
                            }
                        }
                    }
                    default -> sb.append(esc);
                }
            } else {
                sb.append(ch);
            }
        }
        return new ParsedToken(sb.toString(), i);
    }

    private record ParsedToken(String value, int nextIndex) {
    }
}
