package com.craftersgate.plugin.natives;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

    public record Settings(
            boolean enabled,
            int intervalMinutes,
            boolean shareServerName,
            String displayName,
            String typeName,
            String installationId) {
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
            return new Settings(true, 5, false, "", "Network", installationId);
        }

        try {
            return parseSettings(
                    Files.readAllLines(configFile, StandardCharsets.UTF_8), installationId);
        } catch (IOException | RuntimeException ignored) {
            return new Settings(true, 5, false, "", "Network", installationId);
        }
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

        boolean inTelemetrySection = false;
        for (String rawLine : lines) {
            String stripped = stripComment(rawLine);
            if (stripped.trim().isEmpty()) {
                continue;
            }
            int indent = leadingSpaces(stripped);
            String trimmed = stripped.trim();
            if (indent == 0) {
                inTelemetrySection = trimmed.equals("telemetry:");
                continue;
            }
            if (!inTelemetrySection) {
                continue;
            }

            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            String key = trimmed.substring(0, colon).trim();
            String value = unquote(trimmed.substring(colon + 1).trim());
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

        return new Settings(
                enabled, intervalMinutes, shareServerName, displayName, typeName, installationId);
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
                return value.substring(1, value.length() - 1).trim();
            }
        }
        return value;
    }

    private static String stripComment(String line) {
        int hash = line.indexOf('#');
        return hash >= 0 ? line.substring(0, hash) : line;
    }

    private static int leadingSpaces(String line) {
        int count = 0;
        while (count < line.length() && line.charAt(count) == ' ') {
            count++;
        }
        return count;
    }
}
