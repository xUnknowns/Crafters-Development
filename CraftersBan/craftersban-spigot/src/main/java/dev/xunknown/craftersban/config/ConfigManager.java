package dev.xunknown.craftersban.config;

import dev.xunknown.craftersban.CraftersBan;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.logging.Level;

/**
 * CraftersBan — ConfigManager (v2.0)
 *
 * <p>Centralizes loading, versioning, migration, and typed access for all
 * plugin configuration files. Each file carries a {@code config-version} key.
 * When a file is found to be older than the current version the manager will:
 * <ol>
 *   <li>Create a timestamped backup of the old file.</li>
 *   <li>Add any missing keys from the bundled resource defaults.</li>
 *   <li>Update {@code config-version} and save the file.</li>
 * </ol>
 *
 * <p><strong>File ownership:</strong>
 * <ul>
 *   <li>{@code config.yml}              — Server identity (v2)</li>
 *   <li>{@code settings/database.yml}  — Database &amp; HikariCP pool (v1)</li>
 *   <li>{@code settings/punishments.yml} — Punishment rules, tracks, quick-reasons (v1)</li>
 *   <li>{@code settings/modules.yml}   — Feature toggles (v1)</li>
 * </ul>
 */
public final class ConfigManager {

    // ── Config-version constants ──────────────────────────────────────────────
    private static final int VERSION_MAIN          = 3;
    private static final int VERSION_DATABASE      = 3;
    private static final int VERSION_PUNISHMENTS   = 3;
    private static final int VERSION_MODULES       = 3;
    private static final int VERSION_DISCORD_BOT   = 3;

    private static final DateTimeFormatter BACKUP_TIMESTAMP =
        DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    // ── Resource paths (relative inside the plugin data folder) ──────────────
    private static final String PATH_MAIN          = "config.yml";
    private static final String PATH_DATABASE      = "settings/database.yml";
    private static final String PATH_PUNISHMENTS   = "settings/punishments.yml";
    private static final String PATH_MODULES       = "settings/modules.yml";
    private static final String PATH_LOGS_MENU     = "menus/logs.yml";
    private static final String PATH_DISCORD_BOT   = "discord-bot.yml";

    // ── State ─────────────────────────────────────────────────────────────────
    private final CraftersBan plugin;

    private FileConfiguration mainConfig;
    private FileConfiguration databaseConfig;
    private FileConfiguration punishmentsConfig;
    private FileConfiguration modulesConfig;
    private FileConfiguration logsMenuConfig;
    private FileConfiguration discordBotConfig;

    // ─────────────────────────────────────────────────────────────────────────
    //  Construction & lifecycle
    // ─────────────────────────────────────────────────────────────────────────

    public ConfigManager(CraftersBan plugin) {
        this.plugin = plugin;
    }

    /**
     * Loads (or creates) all configuration files. Safe to call on reload.
     */
    public void loadAll() {
        ensureSettingsDirectory();

        mainConfig        = load(PATH_MAIN,        VERSION_MAIN);
        databaseConfig    = load(PATH_DATABASE,    VERSION_DATABASE);
        punishmentsConfig = load(PATH_PUNISHMENTS, VERSION_PUNISHMENTS);
        modulesConfig     = load(PATH_MODULES,     VERSION_MODULES);
        logsMenuConfig    = loadMenu(PATH_LOGS_MENU);
        discordBotConfig  = load(PATH_DISCORD_BOT, VERSION_DISCORD_BOT);

        dev.xunknown.craftersban.utils.TimeFormatter.setFormats(
            getDateFormat(),
            getTimeFormat()
        );
        dev.xunknown.craftersban.utils.TimeFormatter.configureDurationFormat(
            punishmentsConfig.getConfigurationSection("duration-format")
        );

        plugin.getLogger().info("[ConfigManager] All configuration files loaded successfully.");
    }

    /** Convenience alias for reloading. */
    public void reload() {
        loadAll();
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Menu loading logic (no versioning needed for GUI config files)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Loads a menu configuration file. If it doesn't exist on disk it is
     * extracted from the JAR. No version migration is applied — menu files
     * are purely cosmetic and safe to overwrite.
     */
    private FileConfiguration loadMenu(String resourcePath) {
        File file = new File(plugin.getDataFolder(), resourcePath);

        // Ensure parent directories exist (e.g. plugins/CraftersBan/menus/)
        if (!file.getParentFile().exists()) {
            file.getParentFile().mkdirs();
        }

        if (!file.exists()) {
            try {
                plugin.saveResource(resourcePath, false);
                plugin.getLogger().info("[ConfigManager] Created default menu: " + resourcePath);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("[ConfigManager] Menu resource not found in JAR: " + resourcePath);
                // Fall back to reading directly from the JAR stream
                InputStream in = plugin.getResource(resourcePath);
                if (in != null) {
                    return YamlConfiguration.loadConfiguration(
                        new InputStreamReader(in, StandardCharsets.UTF_8));
                }
                return new YamlConfiguration();
            }
        }

        syncWithBundledDefaults(file, resourcePath, null);

        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        // Inject JAR defaults so newly added keys are always available
        InputStream defaultStream = plugin.getResource(resourcePath);
        if (defaultStream != null) {
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
                new InputStreamReader(defaultStream, StandardCharsets.UTF_8));
            config.setDefaults(defaults);
        }
        return config;
    }

    // ─────────────────────────────────────────────────────────────────────────
    //  Core loading logic
    // ─────────────────────────────────────────────────────────────────────────

    private FileConfiguration load(String resourcePath, int expectedVersion) {
        File file = new File(plugin.getDataFolder(), resourcePath);

        // Extract the default from the jar if the file does not exist yet.
        if (!file.exists()) {
            try {
                plugin.saveResource(resourcePath, false);
                plugin.getLogger().info("[ConfigManager] Created default: " + resourcePath);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("[ConfigManager] Resource not found in JAR: " + resourcePath);
                return new YamlConfiguration(); // Empty config — won't crash the plugin
            }
        }

        FileConfiguration rawDisk = YamlConfiguration.loadConfiguration(file);
        int fileVersion = rawDisk.getInt("config-version", 0);

        if (fileVersion < expectedVersion) {
            plugin.getLogger().warning(
                "[ConfigManager] '" + resourcePath + "' is outdated (v" + fileVersion
                + " → v" + expectedVersion + "). Creating backup and adding missing entries..."
            );
            backupFile(file, fileVersion);
            syncWithBundledDefaults(file, resourcePath, expectedVersion);
        } else {
            if (fileVersion > expectedVersion) {
                plugin.getLogger().warning(
                    "[ConfigManager] '" + resourcePath + "' version (v" + fileVersion
                    + ") is NEWER than expected (v" + expectedVersion
                    + "). Plugin may behave unexpectedly."
                );
            }
            syncWithBundledDefaults(file, resourcePath, null);
        }

        FileConfiguration config = YamlConfiguration.loadConfiguration(file);
        injectDefaults(config, resourcePath);
        return config;
    }

    private void syncWithBundledDefaults(File file, String resourcePath, Integer targetVersion) {
        try (InputStream defaultStream = plugin.getResource(resourcePath)) {
            if (defaultStream == null) {
                return;
            }
            YamlFileUpdater.UpdateResult result = YamlFileUpdater.mergeMissingKeys(
                file.toPath(),
                defaultStream,
                dynamicSectionsFor(resourcePath),
                targetVersion
            );
            for (String key : result.addedKeys()) {
                plugin.getLogger().info(
                    "[ConfigManager] Added missing key '" + key + "' to " + resourcePath
                );
            }
            if (result.modified()) {
                plugin.getLogger().info("[ConfigManager] Updated '" + resourcePath + "' without overwriting existing settings.");
            }
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING,
                "[ConfigManager] Could not update missing entries for: " + resourcePath, e
            );
        }
    }

    private java.util.Set<String> dynamicSectionsFor(String resourcePath) {
        if (PATH_PUNISHMENTS.equals(resourcePath)) {
            return java.util.Set.of("quick-reasons", "tracks");
        }
        if (PATH_MODULES.equals(resourcePath)) {
            return java.util.Set.of("sanction-api.authorized-signers");
        }
        return java.util.Set.of();
    }

    /**
     * Sets default values from the bundled JAR resource so that
     * {@code config.get("missing.key")} still returns a sensible value.
     */
    private void injectDefaults(FileConfiguration config, String resourcePath) {
        InputStream defaultStream = plugin.getResource(resourcePath);
        if (defaultStream == null) {
            return;
        }
        YamlConfiguration defaults = YamlConfiguration.loadConfiguration(
            new InputStreamReader(defaultStream, StandardCharsets.UTF_8)
        );
        config.setDefaults(defaults);
    }

    /**
     * Copies the original file to a backup named
     * {@code filename.bak.v<version>_<timestamp>} in the same directory.
     */
    private void backupFile(File original, int version) {
        if (!original.exists()) {
            return;
        }
        String stamp = LocalDateTime.now().format(BACKUP_TIMESTAMP);
        File backup = new File(
            original.getParentFile(),
            original.getName() + ".bak.v" + version + "_" + stamp
        );
        try {
            Files.copy(original.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
            plugin.getLogger().info("[ConfigManager] Backup created: " + backup.getName());
        } catch (IOException e) {
            plugin.getLogger().log(Level.WARNING,
                "[ConfigManager] Could not create backup for: " + original.getName(), e
            );
        }
    }

    private void ensureSettingsDirectory() {
        File settingsDir = new File(plugin.getDataFolder(), "settings");
        if (!settingsDir.exists() && !settingsDir.mkdirs()) {
            plugin.getLogger().warning("[ConfigManager] Could not create settings/ directory.");
        }
    }

    // =========================================================================
    //  TYPED ACCESSORS — settings/database.yml
    // =========================================================================

    /** Returns the configured DB type in lowercase, e.g. {@code "h2"} or {@code "mysql"}. */
    public String getDatabaseType() {
        return databaseConfig.getString("type", "h2").toLowerCase().trim();
    }

    /**
     * Returns {@code true} when the database type is H2 (local).
     * Used by {@code BackendNetworkBridge} to conditionally activate
     * the Plugin Messaging Channel synchronization layer.
     */
    public boolean isLocalDatabase() {
        String type = getDatabaseType();
        return "h2".equals(type) || "sqlite".equals(type);
    }

    public String getDatabaseHost()     { return databaseConfig.getString("host", "localhost"); }
    public int    getDatabasePort()     { return databaseConfig.getInt("port", 3306); }
    public String getDatabaseName()     { return databaseConfig.getString("name", "craftersban"); }
    public String getDatabaseUsername() { return databaseConfig.getString("username", "root"); }
    public String getDatabasePassword() { return databaseConfig.getString("password", ""); }

    public int  getPoolMaxSize()           { return databaseConfig.getInt("pool.maximum-pool-size", 10); }
    public int  getPoolMinIdle()           { return databaseConfig.getInt("pool.minimum-idle", 2); }
    public long getPoolConnectionTimeout() { return databaseConfig.getLong("pool.connection-timeout", 30_000L); }
    public long getPoolIdleTimeout()       { return databaseConfig.getLong("pool.idle-timeout", 600_000L); }
    public long getPoolMaxLifetime()       { return databaseConfig.getLong("pool.max-lifetime", 1_800_000L); }

    // =========================================================================
    //  TYPED ACCESSORS — config.yml (server identity)
    // =========================================================================

    public String getServerName()  { return mainConfig.getString("server-name", "Server"); }
    public String getNetworkName() { return mainConfig.getString("network-name", "Network"); }
    public String getAppealUrl()   { return mainConfig.getString("appeal-url", "appeal.yourserver.com"); }
    public String getLanguage()    { return mainConfig.getString("language", "en"); }
    public String getDateFormat()  { return mainConfig.getString("date-format", "dd/MM/yyyy"); }
    public String getTimeFormat()  { return mainConfig.getString("time-format", "HH:mm:ss"); }

    public String getProxyTcpHost()   { return mainConfig.getString("proxy-tcp.host", "127.0.0.1"); }
    public int    getProxyTcpPort()   { return mainConfig.getInt("proxy-tcp.port", 25590); }
    public String getProxyTcpSecret() { return mainConfig.getString("proxy-tcp.secret", ""); }
    public boolean isTelemetryEnabled() { return mainConfig.getBoolean("telemetry.enabled", true); }

    // =========================================================================
    //  TYPED ACCESSORS — settings/punishments.yml
    // =========================================================================

    public String  getDefaultReason()       { return punishmentsConfig.getString("default-reason", "No reason specified"); }
    public String  getMaxDurationRaw()      { return punishmentsConfig.getString("max-duration", "3650d"); }

    /** Returns max temporary duration in milliseconds, or {@code -1L} when unlimited. */
    public long getMaxDurationMs() {
        String raw = getMaxDurationRaw();
        if (raw == null || raw.isBlank() || "-1".equals(raw.trim())
                || "unlimited".equalsIgnoreCase(raw.trim()) || "none".equalsIgnoreCase(raw.trim())) {
            return -1L;
        }
        long parsed = dev.xunknown.craftersban.utils.DurationParser.parse(raw.trim());
        if (parsed == -2L) {
            return 3650L * 86_400_000L;
        }
        return parsed;
    }

    public long    getExpiryCheckInterval() { return punishmentsConfig.getLong("expiry-check-interval", 60L); }
    public boolean isBroadcastPublic()      { return punishmentsConfig.getBoolean("broadcast-public", true); }
    public boolean isAllowStacking()        { return punishmentsConfig.getBoolean("allow-stacking", false); }
    public boolean isNotifyOnExpiry()       { return punishmentsConfig.getBoolean("notify-on-expiry", true); }
    public boolean isKickOnAllServers()     { return punishmentsConfig.getBoolean("kick-on-all-servers", true); }

    // Protected players
    public boolean      isProtectedPlayersEnabled()          { return punishmentsConfig.getBoolean("protected-players.enabled", true); }
    public String       getProtectedPlayersBypassPermission() { return punishmentsConfig.getString("protected-players.bypass-permission", "craftersban.bypass.protection"); }
    public boolean      isProtectedConsoleOnlyBypass()      { return punishmentsConfig.getBoolean("protected-players.console-only-bypass", true); }
    public boolean      isAllowOpPunishProtected()          { return mainConfig.getBoolean("protection.allow-op-punish-protected", false); }
    public String       getProtectedPlayersMessage()          { return punishmentsConfig.getString("protected-players.message", "&cYou cannot punish that player, they are protected."); }
    public List<String> getProtectedPlayersList()             { return punishmentsConfig.getStringList("protected-players.players"); }

    // Quick reasons
    public String getQuickReason(int id) {
        return punishmentsConfig.getString("quick-reasons." + id, null);
    }

    public List<String> getQuickReasons() {
        var section = punishmentsConfig.getConfigurationSection("quick-reasons");
        if (section == null) {
            return java.util.Collections.emptyList();
        }
        List<String> list = new java.util.ArrayList<>();
        for (String key : section.getKeys(false)) {
            String value = section.getString(key);
            if (value != null && !value.isBlank()) {
                list.add(value);
            }
        }
        return list;
    }

    public List<String> getPunishDurations() {
        return punishmentsConfig.getStringList("punish-durations");
    }

    // Tracks
    public boolean isTracksEnabled() { return punishmentsConfig.getBoolean("tracks.enabled", false); }

    // =========================================================================
    //  TYPED ACCESSORS — settings/modules.yml
    // =========================================================================

    // GeoIP
    public boolean      isGeoIpEnabled()                { return modulesConfig.getBoolean("geoip.enabled", false); }
    public String       getGeoIpDatabasePath()          { return modulesConfig.getString("geoip.database-path", "plugins/CraftersBan/geoip/GeoLite2-City.mmdb"); }
    public boolean      isGeoIpCountryBlacklistEnabled() { return modulesConfig.getBoolean("geoip.country-blacklist.enabled", false); }
    public List<String> getGeoIpBlacklistedCountries()  { return modulesConfig.getStringList("geoip.country-blacklist.countries"); }

    // Feature toggles
    public boolean isDiscordEnabled()        { return modulesConfig.getBoolean("discord.enabled", true); }
    public boolean isUpdateCheckerEnabled()  { return modulesConfig.getBoolean("update-checker.enabled", true); }
    public boolean isUpdateCheckerNotifyOnJoin() { return modulesConfig.getBoolean("update-checker.notify-on-join", true); }
    public boolean isShadowBanEnabled()      { return modulesConfig.getBoolean("shadow-ban.enabled", true); }

    // Logging
    public boolean isLoggingEnabled()    { return modulesConfig.getBoolean("logging.enabled", true); }
    public String  getLogFile()          { return modulesConfig.getString("logging.file", "plugins/CraftersBan/logs/punishments.log"); }
    public String  getLogFormat()        { return modulesConfig.getString("logging.format", "[{date} {time}] [{type}] {staff} -> {player} | Reason: {reason} | Duration: {duration} | ID: #{id}"); }
    public int     getLogMaxFileSizeMb() { return modulesConfig.getInt("logging.max-file-size", 10); }

    // Notifications
    public boolean isNotifyStaffOnJoin()     { return modulesConfig.getBoolean("notifications.notify-staff-on-join", true); }
    public String  getNotifyStaffPermission() { return modulesConfig.getString("notifications.notify-staff-on-join-permission", "craftersban.notify"); }
    public boolean isShowPunishmentCount()   { return modulesConfig.getBoolean("notifications.show-punishment-count", true); }

    // Lockdown
    public boolean isLockdownPersistAcrossRestarts() { return modulesConfig.getBoolean("lockdown.persist-across-restarts", false); }
    public String  getLockdownBypassPermission()      { return modulesConfig.getString("lockdown.bypass-permission", "craftersban.lockdown.bypass"); }

    // Chat control
    public boolean      isChatCommandBlockingEnabled() { return modulesConfig.getBoolean("chat.block-commands-when-muted.enabled", true); }
    public List<String> getMutedBlockedCommands()      { return modulesConfig.getStringList("chat.block-commands-when-muted.commands"); }
    public List<String> getChatFilterBlockedWords()    { return modulesConfig.getStringList("chat-filter.blocked-words"); }

    // Performance
    public int  getCacheSize()           { return modulesConfig.getInt("performance.cache-size", 1000); }
    public boolean isAsyncUuidLookup()   { return modulesConfig.getBoolean("performance.async-uuid-lookup", true); }
    public long getMojangApiTimeout()    { return modulesConfig.getLong("performance.mojang-api-timeout", 5_000L); }

    // Import
    public int     getImportBatchSize()    { return modulesConfig.getInt("import.batch-size", 100); }
    public boolean isImportSkipDuplicates() { return modulesConfig.getBoolean("import.skip-duplicates", true); }

    // Sanction API (RSA Verified)
    public boolean isSanctionApiEnabled() {
        return modulesConfig.getBoolean("sanction-api.enabled", false);
    }

    public boolean isSanctionApiSignatureRequired() {
        return modulesConfig.getBoolean("sanction-api.require-signature", true);
    }

    public String getSanctionApiPublicKey(String sender) {
        return modulesConfig.getString("sanction-api.authorized-signers." + sender + ".public-key", null);
    }

    public List<String> getSanctionApiAllowedSanctions(String sender) {
        return modulesConfig.getStringList("sanction-api.authorized-signers." + sender + ".allowed-sanctions");
    }

    public int getSanctionApiMaxDurationHours(String sender) {
        return modulesConfig.getInt("sanction-api.authorized-signers." + sender + ".max-duration-hours", -1);
    }

    // =========================================================================
    //  RAW CONFIG ACCESS (for components not yet migrated)
    // =========================================================================

    /** Raw main {@code config.yml} — kept for backward-compat with legacy code paths. */
    public FileConfiguration getMainConfig()        { return mainConfig; }
    public FileConfiguration getDatabaseConfig()    { return databaseConfig; }
    public FileConfiguration getPunishmentsConfig() { return punishmentsConfig; }
    public FileConfiguration getModulesConfig()     { return modulesConfig; }

    /** Returns the loaded {@code menus/logs.yml} configuration. */
    public FileConfiguration getLogsMenuConfig()    { return logsMenuConfig; }
    public FileConfiguration getDiscordBotConfig()  { return discordBotConfig; }

    /** Builds parsed {@link dev.xunknown.craftersban.discord.DiscordBotConfigData} for CraftersGate. */
    public dev.xunknown.craftersban.discord.DiscordBotConfigData buildDiscordBotConfigData() {
        File discordBotFile = new File(plugin.getDataFolder(), PATH_DISCORD_BOT);
        java.util.Map<?, ?> rawMap = java.util.Collections.emptyMap();
        if (discordBotFile.exists()) {
            try (java.io.Reader reader = java.nio.file.Files.newBufferedReader(
                    discordBotFile.toPath(), java.nio.charset.StandardCharsets.UTF_8)) {
                Object loaded = new org.yaml.snakeyaml.Yaml().load(reader);
                if (loaded instanceof java.util.Map<?, ?> map) {
                    rawMap = map;
                }
            } catch (IOException e) {
                plugin.getLogger().warning("[ConfigManager] Failed to parse discord-bot.yml: " + e.getMessage());
            }
        }
        String permanentLabel = dev.xunknown.craftersban.utils.TimeFormatter.getPermanentLabel();
        return dev.xunknown.craftersban.discord.DiscordBotConfigData.fromMap(
                rawMap,
                getServerName(),
                getDefaultReason(),
                getMaxDurationMs(),
                permanentLabel,
                "ACTIVE",
                "INACTIVE",
                getProtectedPlayersList()
        );
    }

    /** Builds JSON payload for CraftersGate's native Rust Discord bot. */
    public String buildDiscordBotConfigJson() {
        return buildDiscordBotConfigData().toJson();
    }
}
