package com.craftersgate.plugin.natives;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Loads consolidated telemetry settings from {@code config.yml} and maintains the persistent
 * anonymous {@code installation_id} in {@code telemetry.id}.
 *
 * <p>Deliberately avoids SnakeYAML so Velocity builds (which exclude SnakeYAML) share the exact
 * same config parsing and non-destructive merge behaviour as Bukkit and BungeeCord.</p>
 */
public final class GateTelemetryConfig {

    private static final String CONFIG_FILE = "config.yml";
    private static final String INSTALLATION_ID_FILE = "telemetry.id";

    public record MessageTemplates(
            String prefix,
            String noPermission,
            List<String> help,
            String validating,
            List<String> disabled,
            List<String> coreOffline,
            List<String> accepted,
            List<String> rejectedName,
            List<String> rejectedType,
            List<String> unreachable,
            List<String> rejectedOther,
            List<String> duplicate,
            List<String> stale,
            String suppressedRepeats) {

        public static MessageTemplates defaults() {
            return new MessageTemplates(
                    "&8[&6CraftersGate&8] &7>> &r",
                    "{prefix}&cNo tienes permiso para gestionar la telemetria de CraftersGate.",
                    List.of(
                            "{prefix}&6Comandos de Telemetria:",
                            "{prefix}&f/crafters telemetry status &8- &7Muestra el estado de conexion con el Servidor",
                            "{prefix}&f/crafters telemetry validate &8- &7Recarga config.yml y valida ahora con el Servidor"),
                    "{prefix}&eValidando configuracion de telemetria con el Servidor...",
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&7Servidor: &cDeshabilitado",
                            "{prefix}&7Telemetria: &cDeshabilitada",
                            "{prefix}&7Estado: &fLa telemetria esta deshabilitada en config.yml. No se enviaron ni guardaron datos."),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&7Servidor: &cNo disponible (core nativo desconectado)",
                            "{prefix}&7Motivo: &f{reason}"),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&7Servidor: &aConectado",
                            "{prefix}&7Telemetria: &aHabilitada",
                            "{prefix}&7Listado publico: &f{public_listing}",
                            "{prefix}&7Nombre publico: &f{public_name}",
                            "{prefix}&7IP publica: &f{server_address}",
                            "{prefix}&7Tipo de instalacion: &f{installation_type}",
                            "{prefix}&7Estado del servidor: &a{server_status}",
                            "{prefix}&7Ultimo pulso: &aAceptado",
                            "{prefix}&7Tiempo sumado: &b{uptime_added} minutos"),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&cEl Servidor rechazo el nombre publico.",
                            "{prefix}&7Motivo: &f{reason}",
                            "{prefix}&7Accion: &e{action}",
                            "{prefix}&7Estado: &cEl nombre invalido no fue guardado ni publicado."),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&cEl Servidor rechazo telemetry.type-name.",
                            "{prefix}&7Motivo: &f{reason}",
                            "{prefix}&7Accion: &e{action}"),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&7Servidor: &cSin conexion",
                            "{prefix}&7Telemetria: &aHabilitada",
                            "{prefix}&7Motivo: &f{reason}",
                            "{prefix}&7Accion: &e{action}",
                            "{prefix}&7Estado: &7Se conservaron las estadisticas locales y se reintentara mas tarde."),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&7Servidor: &e{server_connection}",
                            "{prefix}&7Telemetria: &f{telemetry_state}",
                            "{prefix}&7Codigo: &c{code}",
                            "{prefix}&7Motivo: &f{reason}",
                            "{prefix}&7Accion: &e{action}"),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&eEste pulso ya fue procesado por el Servidor.",
                            "{prefix}&7No se sumo tiempo adicional."),
                    List.of(
                            "{prefix}&6CraftersGate Telemetry",
                            "{prefix}&ePulso antiguo ignorado por el Servidor.",
                            "{prefix}&7No se sumo tiempo adicional."),
                    "{prefix}&8Alertas repetidas silenciadas durante el cooldown: &7{count}");
        }
    }

    public record Settings(
            boolean enabled,
            int intervalMinutes,
            boolean shareServerName,
            String displayName,
            String typeName,
            boolean regionEnabled,
            String regionCode,
            boolean shareServerAddress,
            String serverAddress,
            String installationId,
            MessageTemplates messages) {
    }

    private GateTelemetryConfig() {
        throw new AssertionError("No instances.");
    }

    /**
     * Ensures {@code config.yml} exists, non-destructively merges missing keys via the Rust YAML
     * merger when the native library is loaded, and returns the parsed settings.
     */
    public static Settings load(Path dataDirectory, ClassLoader loader) {
        ensureAndMergeConfig(dataDirectory, loader);
        String installationId = loadOrCreateInstallationId(dataDirectory);

        Path configFile = dataDirectory.resolve(CONFIG_FILE);
        if (!Files.exists(configFile)) {
            return defaults(installationId);
        }

        try {
            return parseSettings(
                    Files.readAllLines(configFile, StandardCharsets.UTF_8), installationId);
        } catch (IOException | RuntimeException ignored) {
            return defaults(installationId);
        }
    }

    private static Settings defaults(String installationId) {
        return new Settings(
                true,
                5,
                false,
                "",
                "Network",
                false,
                "",
                false,
                "",
                installationId,
                MessageTemplates.defaults());
    }

    /**
     * Merges missing keys from the packaged {@code config.yml} into an existing file on disk.
     * Requires {@link NativeGate#isLoaded()} to run the Rust YAML merger; otherwise ensures the
     * default file is copied when absent.
     */
    public static void ensureAndMergeConfig(Path dataDirectory, ClassLoader loader) {
        try {
            Files.createDirectories(dataDirectory);
            Path configFile = dataDirectory.resolve(CONFIG_FILE);
            String defaults = readResource(loader, CONFIG_FILE);
            if (!Files.exists(configFile)) {
                if (defaults != null) {
                    Files.writeString(configFile, defaults, StandardCharsets.UTF_8);
                }
                return;
            }
            if (defaults != null && NativeGate.isLoaded()) {
                NativeGate.mergeYaml(configFile.toAbsolutePath().toString(), defaults);
            }
        } catch (IOException | RuntimeException ignored) {
        }
    }

    /**
     * Loads the anonymous installation UUID from {@code telemetry.id}, generating and saving a
     * random UUID v4 on first launch. Falls back to a session-only UUID v4 if disk I/O fails.
     */
    public static String loadOrCreateInstallationId(Path dataDirectory) {
        try {
            Files.createDirectories(dataDirectory);
            Path idFile = dataDirectory.resolve(INSTALLATION_ID_FILE);
            if (Files.isRegularFile(idFile)) {
                String existing = Files.readString(idFile, StandardCharsets.UTF_8).trim();
                if (isValidUuid(existing)) {
                    return existing;
                }
            }
            String generated = UUID.randomUUID().toString();
            Files.writeString(idFile, generated + System.lineSeparator(), StandardCharsets.UTF_8);
            return generated;
        } catch (IOException | RuntimeException ignored) {
            return UUID.randomUUID().toString();
        }
    }

    static Settings parseSettings(List<String> lines, String installationId) {
        boolean enabled = true;
        int intervalMinutes = 5;
        boolean shareServerName = false;
        String displayName = "";
        String typeName = "Network";
        boolean regionEnabled = false;
        String regionCode = "";
        boolean shareServerAddress = false;
        String serverAddress = "";

        MessageTemplates def = MessageTemplates.defaults();
        String msgPrefix = def.prefix();
        String msgNoPermission = def.noPermission();
        List<String> msgHelp = new ArrayList<>();
        String msgValidating = def.validating();
        List<String> msgDisabled = new ArrayList<>();
        List<String> msgCoreOffline = new ArrayList<>();
        List<String> msgAccepted = new ArrayList<>();
        List<String> msgRejectedName = new ArrayList<>();
        List<String> msgRejectedType = new ArrayList<>();
        List<String> msgUnreachable = new ArrayList<>();
        List<String> msgRejectedOther = new ArrayList<>();
        List<String> msgDuplicate = new ArrayList<>();
        List<String> msgStale = new ArrayList<>();
        String msgSuppressedRepeats = def.suppressedRepeats();

        boolean inTelemetrySection = false;
        String subSection = "";
        String activeListKey = "";
        int telemetryIndent = -1;
        int subSectionIndent = -1;
        int listKeyIndent = -1;

        for (String rawLine : lines) {
            String stripped = stripComment(rawLine);
            String trimmed = stripped.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int indent = leadingSpaces(stripped);

            if (indent == 0) {
                inTelemetrySection = trimmed.equals("telemetry:");
                telemetryIndent = inTelemetrySection ? 0 : -1;
                subSection = "";
                activeListKey = "";
                continue;
            }
            if (!inTelemetrySection) {
                continue;
            }

            if (trimmed.startsWith("-") && !activeListKey.isEmpty() && indent >= listKeyIndent) {
                String item = unquote(trimmed.substring(1).trim());
                appendMessageList(activeListKey, item, msgHelp, msgDisabled, msgCoreOffline,
                        msgAccepted, msgRejectedName, msgRejectedType, msgUnreachable,
                        msgRejectedOther, msgDuplicate, msgStale);
                continue;
            }

            if (indent <= telemetryIndent) {
                continue;
            }

            if (subSectionIndent >= 0 && indent <= subSectionIndent) {
                subSection = "";
                subSectionIndent = -1;
                activeListKey = "";
            }

            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = trimmed.substring(0, colon).trim();
            String rawValue = trimmed.substring(colon + 1).trim();

            if (subSection.isEmpty() && rawValue.isEmpty()) {
                if (key.equals("region") || key.equals("server-address") || key.equals("messages")) {
                    subSection = key;
                    subSectionIndent = indent;
                    activeListKey = "";
                }
                continue;
            }

            if ("messages".equals(subSection)) {
                if (rawValue.isEmpty()) {
                    activeListKey = key;
                    listKeyIndent = indent;
                    clearMessageList(key, msgHelp, msgDisabled, msgCoreOffline, msgAccepted,
                            msgRejectedName, msgRejectedType, msgUnreachable, msgRejectedOther,
                            msgDuplicate, msgStale);
                    continue;
                }
                activeListKey = "";
                String val = unquote(rawValue);
                switch (key) {
                    case "prefix" -> msgPrefix = val;
                    case "no-permission" -> msgNoPermission = val;
                    case "validating" -> msgValidating = val;
                    case "suppressed-repeats" -> msgSuppressedRepeats = val;
                    default -> {
                    }
                }
                continue;
            }

            activeListKey = "";
            String value = unquote(rawValue);

            if ("region".equals(subSection)) {
                switch (key) {
                    case "enabled" -> regionEnabled = value.equalsIgnoreCase("true");
                    case "code" -> regionCode = value;
                    default -> {
                    }
                }
                continue;
            }

            if ("server-address".equals(subSection)) {
                switch (key) {
                    case "enabled" -> shareServerAddress = value.equalsIgnoreCase("true");
                    case "address" -> serverAddress = value;
                    default -> {
                    }
                }
                continue;
            }

            switch (key) {
                case "enabled" -> enabled = !value.equalsIgnoreCase("false");
                case "interval-minutes" -> intervalMinutes = parseInterval(value);
                case "share-server-name" -> shareServerName = value.equalsIgnoreCase("true");
                case "display-name" -> displayName = value;
                case "type-name" -> {
                    if (!value.isEmpty()) {
                        typeName = value;
                    }
                }
                default -> {
                }
            }
        }

        MessageTemplates messages = new MessageTemplates(
                msgPrefix,
                msgNoPermission,
                msgHelp.isEmpty() ? def.help() : List.copyOf(msgHelp),
                msgValidating,
                msgDisabled.isEmpty() ? def.disabled() : List.copyOf(msgDisabled),
                msgCoreOffline.isEmpty() ? def.coreOffline() : List.copyOf(msgCoreOffline),
                msgAccepted.isEmpty() ? def.accepted() : List.copyOf(msgAccepted),
                msgRejectedName.isEmpty() ? def.rejectedName() : List.copyOf(msgRejectedName),
                msgRejectedType.isEmpty() ? def.rejectedType() : List.copyOf(msgRejectedType),
                msgUnreachable.isEmpty() ? def.unreachable() : List.copyOf(msgUnreachable),
                msgRejectedOther.isEmpty() ? def.rejectedOther() : List.copyOf(msgRejectedOther),
                msgDuplicate.isEmpty() ? def.duplicate() : List.copyOf(msgDuplicate),
                msgStale.isEmpty() ? def.stale() : List.copyOf(msgStale),
                msgSuppressedRepeats);

        return new Settings(
                enabled,
                intervalMinutes,
                shareServerName,
                displayName,
                typeName,
                regionEnabled,
                regionCode,
                shareServerAddress,
                serverAddress,
                installationId,
                messages);
    }

    private static void clearMessageList(
            String key,
            List<String> help,
            List<String> disabled,
            List<String> coreOffline,
            List<String> accepted,
            List<String> rejectedName,
            List<String> rejectedType,
            List<String> unreachable,
            List<String> rejectedOther,
            List<String> duplicate,
            List<String> stale) {
        List<String> target = selectList(key, help, disabled, coreOffline, accepted,
                rejectedName, rejectedType, unreachable, rejectedOther, duplicate, stale);
        if (target != null) {
            target.clear();
        }
    }

    private static void appendMessageList(
            String key,
            String item,
            List<String> help,
            List<String> disabled,
            List<String> coreOffline,
            List<String> accepted,
            List<String> rejectedName,
            List<String> rejectedType,
            List<String> unreachable,
            List<String> rejectedOther,
            List<String> duplicate,
            List<String> stale) {
        List<String> target = selectList(key, help, disabled, coreOffline, accepted,
                rejectedName, rejectedType, unreachable, rejectedOther, duplicate, stale);
        if (target != null) {
            target.add(item);
        }
    }

    private static List<String> selectList(
            String key,
            List<String> help,
            List<String> disabled,
            List<String> coreOffline,
            List<String> accepted,
            List<String> rejectedName,
            List<String> rejectedType,
            List<String> unreachable,
            List<String> rejectedOther,
            List<String> duplicate,
            List<String> stale) {
        return switch (key) {
            case "help" -> help;
            case "disabled" -> disabled;
            case "core-offline" -> coreOffline;
            case "accepted" -> accepted;
            case "rejected-name" -> rejectedName;
            case "rejected-type" -> rejectedType;
            case "unreachable" -> unreachable;
            case "rejected-other" -> rejectedOther;
            case "duplicate" -> duplicate;
            case "stale" -> stale;
            default -> null;
        };
    }

    private static int parseInterval(String raw) {
        try {
            int parsed = Integer.parseInt(raw);
            return Math.max(1, Math.min(15, parsed));
        } catch (NumberFormatException ignored) {
            return 5;
        }
    }

    private static boolean isValidUuid(String candidate) {
        if (candidate.length() < 8 || candidate.length() > 64) {
            return false;
        }
        try {
            UUID.fromString(candidate);
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static String readResource(ClassLoader loader, String path) {
        try (InputStream in = loader.getResourceAsStream(path)) {
            if (in == null) {
                return null;
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException ignored) {
            return null;
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2) {
            char first = value.charAt(0);
            char last = value.charAt(value.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                return value.substring(1, value.length() - 1);
            }
        }
        return value;
    }

    /** Strips YAML comments outside quotes so {@code &#RRGGBB} and {@code <#RRGGBB>} survive. */
    static String stripComment(String line) {
        boolean inSingle = false;
        boolean inDouble = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\'' && !inDouble) {
                inSingle = !inSingle;
            } else if (c == '"' && !inSingle && (i == 0 || line.charAt(i - 1) != '\\')) {
                inDouble = !inDouble;
            } else if (c == '#' && !inSingle && !inDouble) {
                if (i == 0 || Character.isWhitespace(line.charAt(i - 1))) {
                    return line.substring(0, i);
                }
            }
        }
        return line;
    }

    private static int leadingSpaces(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }
}
