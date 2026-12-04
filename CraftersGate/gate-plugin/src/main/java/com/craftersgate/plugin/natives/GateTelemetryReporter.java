package com.craftersgate.plugin.natives;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Shared administrative telemetry presenter, colorizer and JSON parser used across Paper,
 * BungeeCord and Velocity.
 *
 * <p>Only the interactive command messages ({@code /crafters telemetry status|validate}) are loaded
 * from {@code telemetry.messages} in {@code config.yml}; background diagnostic alerts stay in
 * code.</p>
 */
public final class GateTelemetryReporter {

    public static final String PERMISSION = "craftersgate.telemetry";

    private static final int MAX_DRAIN_PER_TICK = 16;
    private static final Pattern HEX_AMP = Pattern.compile("&#([0-9a-fA-F]{6})");
    private static final Pattern HEX_TAG = Pattern.compile("<#([0-9a-fA-F]{6})>");
    private static final Pattern MINI_TAG = Pattern.compile("</?([a-zA-Z_]+)>");
    private static final Map<String, String> MINI_TO_LEGACY = Map.ofEntries(
            Map.entry("black", "\u00a70"),
            Map.entry("dark_blue", "\u00a71"),
            Map.entry("dark_green", "\u00a72"),
            Map.entry("dark_aqua", "\u00a73"),
            Map.entry("dark_red", "\u00a74"),
            Map.entry("dark_purple", "\u00a75"),
            Map.entry("gold", "\u00a76"),
            Map.entry("gray", "\u00a77"),
            Map.entry("grey", "\u00a77"),
            Map.entry("dark_gray", "\u00a78"),
            Map.entry("dark_grey", "\u00a78"),
            Map.entry("blue", "\u00a79"),
            Map.entry("green", "\u00a7a"),
            Map.entry("aqua", "\u00a7b"),
            Map.entry("red", "\u00a7c"),
            Map.entry("light_purple", "\u00a7d"),
            Map.entry("yellow", "\u00a7e"),
            Map.entry("white", "\u00a7f"),
            Map.entry("obfuscated", "\u00a7k"),
            Map.entry("obf", "\u00a7k"),
            Map.entry("bold", "\u00a7l"),
            Map.entry("b", "\u00a7l"),
            Map.entry("strikethrough", "\u00a7m"),
            Map.entry("st", "\u00a7m"),
            Map.entry("underlined", "\u00a7n"),
            Map.entry("u", "\u00a7n"),
            Map.entry("italic", "\u00a7o"),
            Map.entry("i", "\u00a7o"),
            Map.entry("reset", "\u00a7r"),
            Map.entry("r", "\u00a7r"));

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
            boolean shareServerAddress,
            String serverAddress,
            String serverStatus,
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
                    settings.shareServerName() ? settings.displayName() : "",
                    settings.regionEnabled(),
                    settings.regionEnabled() ? settings.regionCode() : "",
                    settings.shareServerAddress(),
                    settings.shareServerAddress() ? settings.serverAddress() : "");
        }
        return settings;
    }

    /** Sends a fast best-effort {@code offline} signal when the server disables cleanly. */
    public static void notifyShutdown() {
        if (NativeGate.isLoaded()) {
            NativeGate.shutdownTelemetry();
        }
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
     * Re-reads {@code config.yml}, triggers an immediate Server validation pulse and returns the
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

    /** Loads the editable command templates from {@code config.yml}. */
    public static GateTelemetryConfig.MessageTemplates loadCommandMessages(
            Path dataDirectory, ClassLoader loader) {
        return GateTelemetryConfig.load(dataDirectory, loader).messages();
    }

    /** Formats {@code /crafters telemetry status|validate} lines using {@code telemetry.messages}. */
    public static List<String> formatCommandLines(
            TelemetryView view, GateTelemetryConfig.MessageTemplates templates) {
        GateTelemetryConfig.MessageTemplates tpl = templates != null
                ? templates
                : GateTelemetryConfig.MessageTemplates.defaults();

        String code = view.code();
        List<String> rawLines;
        if ((!view.enabled() && !"INVALID_SIGNATURE".equals(code) && !"CORE_OFFLINE".equals(code))
                || "TELEMETRY_DISABLED".equals(code)) {
            rawLines = tpl.disabled();
        } else if ("CORE_OFFLINE".equals(code)) {
            rawLines = tpl.coreOffline();
        } else if ("INVALID_DISPLAY_NAME".equals(code)) {
            rawLines = tpl.rejectedName();
        } else if ("INVALID_INSTALLATION_TYPE".equals(code)) {
            rawLines = tpl.rejectedType();
        } else if ("WORKER_ERROR".equals(code)) {
            rawLines = tpl.unreachable();
        } else if ("DUPLICATE_PULSE".equals(code)) {
            rawLines = tpl.duplicate();
        } else if ("STALE_PULSE".equals(code)) {
            rawLines = tpl.stale();
        } else if ("ACCEPTED".equals(code)) {
            rawLines = tpl.accepted();
        } else {
            rawLines = tpl.rejectedOther();
        }

        boolean publicListed = view.shareServerName() && !view.displayName().isBlank();
        String serverAddress = view.shareServerAddress() && !view.serverAddress().isBlank()
                ? view.serverAddress()
                : "No compartida";
        String installationType = view.installationType().isBlank() ? "Network" : view.installationType();
        String serverStatus = "offline".equalsIgnoreCase(view.serverStatus()) ? "Offline" : "Online";
        String serverConn = view.workerReachable() ? "Conectado" : "Pendiente";
        String telemetryState = view.enabled() ? "Habilitada" : "Deshabilitada";
        String actionFallback = defaultActionFor(code);
        String reason = view.message().isBlank() ? code : view.message();
        String action = view.action().isBlank() ? actionFallback : view.action();

        List<String> out = new ArrayList<>(rawLines.size() + 1);
        for (String line : rawLines) {
            String expanded = applyPlaceholders(
                    line,
                    tpl.prefix(),
                    code,
                    reason,
                    action,
                    publicListed ? "Aceptado" : "Anonimo (share-server-name: false)",
                    publicListed ? view.displayName() : "Anonimo",
                    serverAddress,
                    installationType,
                    serverStatus,
                    serverConn,
                    telemetryState,
                    view.uptimeAddedMinutes(),
                    view.suppressedRepeats());
            out.add(colorizeLegacy(expanded));
        }

        if (view.suppressedRepeats() > 0 && !tpl.suppressedRepeats().isBlank()
                && !"ACCEPTED".equals(code) && !"TELEMETRY_DISABLED".equals(code)) {
            String suppressed = applyPlaceholders(
                    tpl.suppressedRepeats(),
                    tpl.prefix(),
                    code,
                    reason,
                    action,
                    "",
                    "",
                    serverAddress,
                    installationType,
                    serverStatus,
                    serverConn,
                    telemetryState,
                    view.uptimeAddedMinutes(),
                    view.suppressedRepeats());
            out.add(colorizeLegacy(suppressed));
        }
        return out;
    }

    public static List<String> formatHelpLines(GateTelemetryConfig.MessageTemplates templates) {
        GateTelemetryConfig.MessageTemplates tpl = templates != null
                ? templates
                : GateTelemetryConfig.MessageTemplates.defaults();
        List<String> out = new ArrayList<>(tpl.help().size());
        for (String line : tpl.help()) {
            out.add(colorizeLegacy(line.replace("{prefix}", tpl.prefix())));
        }
        return out;
    }

    public static String formatSingleMessage(
            String template, GateTelemetryConfig.MessageTemplates templates) {
        GateTelemetryConfig.MessageTemplates tpl = templates != null
                ? templates
                : GateTelemetryConfig.MessageTemplates.defaults();
        String text = template == null ? "" : template;
        return colorizeLegacy(text.replace("{prefix}", tpl.prefix()));
    }

    /** Translates {@code &}, {@code &#RRGGBB}, {@code <#RRGGBB>} and basic tags into legacy {@code §}. */
    public static String colorizeLegacy(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String text = replaceHex(HEX_AMP, raw);
        text = replaceHex(HEX_TAG, text);

        Matcher mini = MINI_TAG.matcher(text);
        StringBuilder miniOut = new StringBuilder(text.length());
        while (mini.find()) {
            String full = mini.group(0);
            String tag = mini.group(1).toLowerCase(Locale.ROOT);
            String code = MINI_TO_LEGACY.get(tag);
            if (code != null) {
                String replacement = full.startsWith("</") ? "\u00a7r" : code;
                mini.appendReplacement(miniOut, Matcher.quoteReplacement(replacement));
            } else {
                mini.appendReplacement(miniOut, Matcher.quoteReplacement(full));
            }
        }
        mini.appendTail(miniOut);
        text = miniOut.toString();

        StringBuilder out = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char current = text.charAt(i);
            if (current == '&' && i + 1 < text.length() && isLegacyCode(text.charAt(i + 1))) {
                out.append('\u00a7').append(Character.toLowerCase(text.charAt(++i)));
            } else {
                out.append(current);
            }
        }
        return out.toString();
    }

    private static String replaceHex(Pattern pattern, String input) {
        Matcher matcher = pattern.matcher(input);
        StringBuilder sb = new StringBuilder(input.length());
        while (matcher.find()) {
            String hex = matcher.group(1).toLowerCase(Locale.ROOT);
            StringBuilder legacyHex = new StringBuilder(14).append("\u00a7x");
            for (int i = 0; i < hex.length(); i++) {
                legacyHex.append('\u00a7').append(hex.charAt(i));
            }
            matcher.appendReplacement(sb, Matcher.quoteReplacement(legacyHex.toString()));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static boolean isLegacyCode(char c) {
        return "0123456789abcdefklmnorx".indexOf(Character.toLowerCase(c)) >= 0;
    }

    private static String applyPlaceholders(
            String raw,
            String prefix,
            String code,
            String reason,
            String action,
            String publicListing,
            String publicName,
            String serverAddress,
            String installationType,
            String serverStatus,
            String serverConn,
            String telemetryState,
            long uptimeAdded,
            long suppressedRepeats) {
        return raw.replace("{prefix}", prefix)
                .replace("{code}", code)
                .replace("{reason}", reason)
                .replace("{action}", action)
                .replace("{public_listing}", publicListing)
                .replace("{public_name}", publicName)
                .replace("{server_address}", serverAddress)
                .replace("{installation_type}", installationType)
                .replace("{server_status}", serverStatus)
                .replace("{server_connection}", serverConn)
                .replace("{telemetry_state}", telemetryState)
                .replace("{uptime_added}", Long.toString(uptimeAdded))
                .replace("{count}", Long.toString(suppressedRepeats));
    }

    private static String defaultActionFor(String code) {
        if ("INVALID_DISPLAY_NAME".equals(code)) {
            return "Actualiza telemetry.display-name en config.yml e intentalo de nuevo.";
        }
        if ("INVALID_INSTALLATION_TYPE".equals(code)) {
            return "Usa Organization, Network o Standalone en telemetry.type-name.";
        }
        return "Revisa config.yml e intentalo de nuevo.";
    }

    /** Background console/admin notices remain hardcoded in code (independent of config.yml). */
    static void emitNotice(TelemetryView notice, LogSink sink) {
        String level = notice.level();
        if ("debug".equalsIgnoreCase(level)) {
            if ("DUPLICATE_PULSE".equals(notice.code())) {
                sink.debug("Telemetry pulse already processed. No additional uptime was added.");
            } else if ("STALE_PULSE".equals(notice.code())) {
                sink.debug("Stale telemetry pulse ignored by the Server.");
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
                sink.warn("[Telemetry] The Server could not be reached. Telemetry will retry later.");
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

        if ((!view.enabled() && !"INVALID_SIGNATURE".equals(code) && !"CORE_OFFLINE".equals(code))
                || "TELEMETRY_DISABLED".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Server status: Disabled");
            lines.add("Telemetry: Disabled");
            lines.add("Status: Telemetry is disabled in CraftersGate configuration. No data was sent or stored.");
            return lines;
        }

        if ("CORE_OFFLINE".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Server status: Unavailable (native core offline)");
            lines.add("Reason: " + view.message());
            return lines;
        }

        if ("INVALID_DISPLAY_NAME".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("The Server rejected the public server name.");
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
            lines.add("The Server rejected telemetry.type-name.");
            lines.add("Reason: " + view.message());
            lines.add("Action: " + (view.action().isBlank()
                    ? "Update telemetry.type-name in config.yml and try again."
                    : view.action()));
            appendRepeats(lines, view);
            return lines;
        }

        if ("WORKER_ERROR".equals(code)) {
            lines.add("CraftersGate Telemetry");
            lines.add("Server status: Unreachable");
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
            lines.add("Stale telemetry pulse ignored by the Server.");
            lines.add("No additional uptime was added.");
            return lines;
        }

        if ("ACCEPTED".equals(code)) {
            boolean publicListed = view.shareServerName() && !view.displayName().isBlank();
            lines.add("CraftersGate Telemetry");
            lines.add("Server status: Connected");
            lines.add("Telemetry: Enabled");
            lines.add("Public listing: " + (publicListed ? "Accepted" : "Anonymous (share-server-name: false)"));
            lines.add("Public name: " + (publicListed ? view.displayName() : "Anonymous"));
            lines.add("Installation type: " + (view.installationType().isBlank() ? "Network" : view.installationType()));
            lines.add("Last pulse: Accepted");
            lines.add("Uptime added: " + view.uptimeAddedMinutes() + " minutes");
            return lines;
        }

        lines.add("CraftersGate Telemetry");
        lines.add("Server status: " + (view.workerReachable() ? "Connected" : "Pending"));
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
                "/crafters telemetry status   - Show Server connectivity, privacy mode and last verdict",
                "/crafters telemetry validate - Reload telemetry config and validate with the Server now");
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
        return Collections.emptyList();
    }

    private static List<String> filterPrefix(List<String> options, String prefix) {
        String lower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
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
                false,
                "",
                "offline",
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
                Boolean.parseBoolean(map.getOrDefault("share_server_address", "false")),
                map.getOrDefault("server_address", ""),
                map.getOrDefault("server_status", "online"),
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
