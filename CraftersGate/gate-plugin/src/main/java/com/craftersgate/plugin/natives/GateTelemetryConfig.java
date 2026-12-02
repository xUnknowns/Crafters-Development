package com.craftersgate.plugin.natives;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Reads {@code telemetry.enabled} from {@code config.yml} without pulling a YAML parser into
 * platforms like Velocity that exclude SnakeYAML.
 */
public final class GateTelemetryConfig {

    private GateTelemetryConfig() {
        throw new AssertionError("No instances.");
    }

    /**
     * Copies the packaged {@code config.yml} into {@code dataDirectory} if absent and returns
     * whether {@code telemetry.enabled} is active (defaults to {@code true}).
     */
    public static boolean isEnabled(Path dataDirectory, ClassLoader loader) {
        try {
            Files.createDirectories(dataDirectory);
            Path configFile = dataDirectory.resolve("config.yml");
            if (!Files.exists(configFile)) {
                try (InputStream in = loader.getResourceAsStream("config.yml")) {
                    if (in != null) {
                        Files.copy(in, configFile);
                    }
                }
            }
            if (!Files.exists(configFile)) {
                return true;
            }
            return parseEnabled(Files.readAllLines(configFile, StandardCharsets.UTF_8));
        } catch (IOException | RuntimeException ignored) {
            return true;
        }
    }

    static boolean parseEnabled(List<String> lines) {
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
            if (inTelemetrySection && trimmed.startsWith("enabled:")) {
                String value = trimmed.substring("enabled:".length()).trim()
                        .replace("\"", "")
                        .replace("'", "")
                        .trim();
                return !value.equalsIgnoreCase("false");
            }
        }
        return true;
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
