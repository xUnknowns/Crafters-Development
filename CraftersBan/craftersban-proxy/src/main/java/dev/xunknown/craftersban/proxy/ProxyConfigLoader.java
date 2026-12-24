package dev.xunknown.craftersban.proxy;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.yaml.snakeyaml.Yaml;

public final class ProxyConfigLoader {
    private ProxyConfigLoader() {
    }

    @SuppressWarnings("unchecked")
    public static ProxyConfig load(Path dataDirectory) throws IOException {
        Path configPath = dataDirectory.resolve("proxy-config.yml");
        Yaml yaml = new Yaml();

        try (Reader reader = Files.newBufferedReader(configPath, StandardCharsets.UTF_8)) {
            Map<String, Object> root = yaml.load(reader);
            ProxyConfig config = new ProxyConfig();
            if (root == null) {
                return config;
            }

            config.setNetworkName(stringValue(root.get("network-name"), "MyNetwork"));
            config.setBroadcastNetworkWide(booleanValue(root.get("broadcast-network-wide"), true));
            config.setKickFromAllServers(booleanValue(root.get("kick-from-all-servers"), true));
            config.setNetworkLockdown(booleanValue(root.get("network-lockdown"), true));
            config.setTcpEnabled(booleanValue(root.get("tcp-enabled"), true));
            config.setTcpPort(intValue(root.get("tcp-port"), 25590));
            config.setTcpBindHost(stringValue(root.get("tcp-bind-host"), "localhost"));
            config.setTcpSecret(stringValue(root.get("tcp-secret"), ""));
            config.setTelemetryEnabled(booleanValue(root.get("telemetry-enabled"), true));

            Object databaseNode = root.get("database");
            if (databaseNode instanceof Map) {
                Map<String, Object> database = (Map<String, Object>) databaseNode;
                config.setDatabaseType(stringValue(database.get("type"), "h2"));
                config.setHost(stringValue(database.get("host"), "localhost"));
                config.setPort(intValue(database.get("port"), 3306));
                config.setName(stringValue(database.get("name"), "craftersban"));
                config.setUsername(stringValue(database.get("username"), "root"));
                config.setPassword(stringValue(database.get("password"), ""));
            }

            return config;
        }
    }

    public static void ensureDefaultFiles(ClassLoader classLoader, Path dataDirectory) throws IOException {
        Path proxyConfigPath = dataDirectory.resolve("proxy-config.yml");
        Path discordBotPath = dataDirectory.resolve("discord-bot.yml");
        ProxyResourceUtils.copyIfMissing(classLoader, "proxy-config.yml", proxyConfigPath);
        ProxyResourceUtils.copyIfMissing(classLoader, "discord-bot.yml", discordBotPath);

        try (java.io.InputStream proxyDefaults = classLoader.getResourceAsStream("proxy-config.yml")) {
            dev.xunknown.craftersban.config.YamlFileUpdater.mergeMissingKeys(
                proxyConfigPath, proxyDefaults, java.util.Set.of(), null);
        }
        try (java.io.InputStream botDefaults = classLoader.getResourceAsStream("discord-bot.yml")) {
            dev.xunknown.craftersban.config.YamlFileUpdater.mergeMissingKeys(
                discordBotPath, botDefaults, java.util.Set.of(), 3);
        }
    }

    public static dev.xunknown.craftersban.discord.DiscordBotConfigData loadDiscordBotConfig(
            Path dataDirectory, String networkName) {
        Path botPath = dataDirectory.resolve("discord-bot.yml");
        Map<?, ?> rawMap = java.util.Collections.emptyMap();
        if (Files.exists(botPath)) {
            Yaml yaml = new Yaml();
            try (Reader reader = Files.newBufferedReader(botPath, StandardCharsets.UTF_8)) {
                Object loaded = yaml.load(reader);
                if (loaded instanceof Map<?, ?> map) {
                    rawMap = map;
                }
            } catch (IOException ignored) {
            }
        }
        return dev.xunknown.craftersban.discord.DiscordBotConfigData.fromMap(
                rawMap,
                networkName,
                "No reason specified",
                3650L * 86_400_000L,
                "Permanent",
                "ACTIVE",
                "INACTIVE"
        );
    }

    public static String loadDiscordBotConfigJson(Path dataDirectory, String networkName) {
        return loadDiscordBotConfig(dataDirectory, networkName).toJson();
    }

    private static String stringValue(Object value, String fallback) {
        return value == null ? fallback : String.valueOf(value);
    }

    private static boolean booleanValue(Object value, boolean fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Boolean) {
            return (Boolean) value;
        }
        return Boolean.parseBoolean(String.valueOf(value));
    }

    private static int intValue(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }
}
