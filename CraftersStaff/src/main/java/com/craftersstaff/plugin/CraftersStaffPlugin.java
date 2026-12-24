package com.craftersstaff.plugin;

import org.bukkit.Bukkit;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;

import com.craftersstaff.plugin.commands.*;

import com.craftersstaff.plugin.listeners.*;
import com.craftersstaff.plugin.network.StaffMessenger;
import com.craftersstaff.plugin.managers.*;
import com.craftersstaff.plugin.module.PluginModule;
import com.craftersstaff.plugin.gate.StaffActuator;
import com.craftersstaff.plugin.gate.StaffEffectHandlers;
import com.craftersstaff.plugin.gate.StaffGate;
import com.craftersstaff.plugin.gate.StaffLocalState;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.RecordsMigrator;
import com.craftersstaff.plugin.gate.RecordsWire;
import com.craftersstaff.plugin.gate.StoreSettings;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.craftersstaff.plugin.tasks.ActionBarTask;
import com.craftersstaff.plugin.utils.EnvironmentDetector;
import com.craftersstaff.plugin.utils.EnvironmentType;
import com.craftersstaff.plugin.utils.PlaceholderHook;
import com.craftersstaff.plugin.utils.StaffNetworkMessageListener;
import com.craftersstaff.plugin.utils.UpdateChecker;
import com.craftersstaff.plugin.utils.PluginInfo;
import com.craftersstaff.plugin.utils.ConsoleUtil;


import com.craftersstaff.proxy.shared.NetworkMessageManager;
import com.craftersstaff.proxy.shared.StaffModePersistence;
import com.craftersstaff.utils.MessageUtils;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CraftersStaffPlugin extends JavaPlugin {
    private static CraftersStaffPlugin instance;
    private Injector injector;
    private EnvironmentType environmentType = EnvironmentType.STANDALONE;
    private final Map<String, String> initialCommandNames = new HashMap<>();
    private final Map<String, Integer> serverStaffCounts = new ConcurrentHashMap<>();
    private int proxyStaffCount = 0;

    private StaffNetworkMessageListener staffNetworkMessageListener;
    private NetworkMessageManager networkMessageManager;
    private StaffModePersistence staffModePersistence;
    private com.craftersstaff.api.synergy.CraftersStaffSynergyManager synergyAPI;

    private StaffGate staffGate;
    private RecordsClient records;
    private final StaffLocalState localState = new StaffLocalState();

    public Injector getInjector() {
        return injector;
    }

    public NetworkMessageManager getNetworkMessageManager() {
        return networkMessageManager;
    }

    public StaffModePersistence getStaffModePersistence() {
        return staffModePersistence;
    }

    @Override
    public void onLoad() {
        // CraftersStaff ships no JDBC driver any more: the database lives in gate-core-rust, and
        // sqlx links the drivers it needs into the native library. Nothing has to be downloaded
        // at runtime, so there is no window where a missing download breaks the first start.
    }

    @Override
    public void onEnable() {
        instance = this;
        // Measured from the first line of onEnable, so the Ready row is the real boot cost.
        long startedAt = System.nanoTime();

        // Paper 1.16+ platform guard: reject Spigot-only, CraftBukkit-only, or pre-1.16 servers cleanly.
        com.craftersstaff.plugin.utils.BackendPlatform backendPlatform =
                com.craftersstaff.plugin.utils.BackendPlatform.detect();
        if (!backendPlatform.isSupported()) {
            ConsoleUtil.rule(this);
            ConsoleUtil.brand(this, "CRAFTERSSTAFF", PluginInfo.version(this));
            ConsoleUtil.field(this, "Platform", "&c" + backendPlatform.summary() + " (UNSUPPORTED)");
            ConsoleUtil.field(this, "Status", "&cDISABLED &7- incompatible server software or version");
            ConsoleUtil.note(this, "&c" + backendPlatform.rejectionReason());
            ConsoleUtil.rule(this);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Data folder first: every bundled YAML ends up here.
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        // Guice graph: every manager below is a singleton resolved from this injector.
        ConsoleUtil.phase(this, "Core", "Building the Guice module graph");
        injector = Guice.createInjector(new PluginModule(this));

        environmentType = EnvironmentDetector.detect(this);

        // Initialize localized messages system
        MessageUtils.initialize(this);

        // Vanish, freeze and staff chat live in gate-core-rust now. Without the core there would be
        // two sources of truth for the same sets, so the plugin refuses to start instead.
        if (!connectGateBridge()) {
            return;
        }

        // The records pool is opened once, before commands and listeners exist, so the first
        // command already finds a ready store. A failure is reported but does not disable the
        // plugin: vanish, freeze and staff mode keep working without a database.
        openRecordsStore();

        // Optional integrations are probed here, not assumed.
        getUpdateChecker().checkForUpdates();

        com.craftersstaff.plugin.utils.PlaceholderHook hook = injector.getInstance(com.craftersstaff.plugin.utils.PlaceholderHook.class);
        if (hook.hasPAPI()) {
            com.craftersstaff.plugin.placeholders.CraftersStaffExpansion placeholderExpansion = new com.craftersstaff.plugin.placeholders.CraftersStaffExpansion(this);
            placeholderExpansion.register();
        }

        runMigrations();

        ConsoleUtil.debug(this, "Environment detected: " + environmentType);

        if (environmentType == EnvironmentType.PROXY) {
            createProxyConfig();
        }

        staffNetworkMessageListener = new StaffNetworkMessageListener(this);
        // Delegate Channel Registration to our CraftersGate-verified Messenger (no legacy BungeeCord channel)
        StaffMessenger messenger = injector.getInstance(StaffMessenger.class);
        messenger.registerChannels();
        
        // Incoming channel for proxy-backend CraftersStaff bridge (handled alongside CraftersGate)
        getServer().getMessenger().registerIncomingPluginChannel(this, "craftersstaff:main", staffNetworkMessageListener);

        // Commands
        registerCommands();

        // Listeners
        registerEvents();

        // Initialize Network Message Manager
        networkMessageManager = new NetworkMessageManager(this);
        ConsoleUtil.phase(this, "Network", "Message manager online");

        // Initialize Staff Mode Persistence
        staffModePersistence = new StaffModePersistence(this);
        ConsoleUtil.phase(this, "State", "Staff mode persistence restored");

        // Start automatic tasks
        startTasks();
        scheduleProxyHandshakeFallback();

        // Initialize and register Crafters Synergy API
        synergyAPI = new com.craftersstaff.api.synergy.CraftersStaffSynergyManager(this);
        getServer().getServicesManager().register(
            com.craftersstaff.api.synergy.CraftersStaffSynergyAPI.class,
            synergyAPI,
            this,
            org.bukkit.plugin.ServicePriority.Normal
        );
        ConsoleUtil.phase(this, "API", "Crafters Synergy published on the services manager");

        sendStartupBranding(startedAt);
    }

    @Override
    public void onDisable() {
        if (injector == null) return;
        
        // Flush the in-memory staff state before the manager goes away.
        if (getStaffManager() != null) {
            getStaffManager().saveAll();
        }

        // Release the plugin channels before the plugin is unloaded.
        StaffMessenger messenger = injector.getInstance(StaffMessenger.class);
        if (messenger != null) {
            messenger.unregisterChannels();
        }
        getServer().getMessenger().unregisterIncomingPluginChannel(this, "craftersstaff:main");

        if (staffGate != null) {
            staffGate.reportDisabled();
        }
        MessageUtils.shutdown();
        getServer().getScheduler().cancelTasks(this);

        staffGate = null;
        ConsoleUtil.info(this, "Disabled - staff state saved and channels released.");
    }

    private void registerCommands() {
        FileConfiguration commandsConfig = getConfigManager().getConfig("commands");
        if (commandsConfig == null) {
            ConsoleUtil.warn(this, "commands.yml not loaded, skipping dynamic command registration.");
            return;
        }

        ConfigurationSection commandsSection = commandsConfig.getConfigurationSection("commands");
        if (commandsSection == null) {
            ConsoleUtil.warn(this, "No 'commands' section found in commands.yml.");
            return;
        }

        CommandMap commandMap = getServerCommandMap();
        if (commandMap == null) {
            com.craftersstaff.plugin.utils.ConsoleUtil.error(this, "Could not access CommandMap, commands will not be registered.");
            return;
        }

        initialCommandNames.clear();
        Map<String, PluginCommand> createdCommands = new HashMap<>();

        for (String key : commandsSection.getKeys(false)) {
            ConfigurationSection section = commandsSection.getConfigurationSection(key);
            if (section == null) {
                continue;
            }

            if (!section.getBoolean("enabled", true)) {
                continue;
            }

            String name = section.getString("name");
            if (name == null || name.trim().isEmpty()) {
                continue;
            }

            PluginCommand pluginCommand = createPluginCommand(name);
            if (pluginCommand == null) {
                continue;
            }

            java.util.List<String> aliases = section.getStringList("aliases");
            java.util.List<String> allAliases = new java.util.ArrayList<>();
            if (aliases != null && !aliases.isEmpty()) {
                allAliases.addAll(aliases);
            }
            String safeAlias = ("cstaff_" + name).toLowerCase(java.util.Locale.ROOT);
            if (!allAliases.contains(safeAlias)) {
                allAliases.add(safeAlias);
            }
            pluginCommand.setAliases(allAliases);

            initialCommandNames.put(key, name.toLowerCase());
            commandMap.register(PluginInfo.name(this).toLowerCase(), pluginCommand);
            createdCommands.put(key, pluginCommand);
        }



        for (String originalName : initialCommandNames.keySet()) {
            String key = originalName.toLowerCase();
            PluginCommand pluginCommand = createdCommands.get(key);

            if (pluginCommand == null) continue;

            switch (key) {
                case "staff-mode": {
                    StaffCommand staffCommand = injector.getInstance(StaffCommand.class);
                    pluginCommand.setExecutor(staffCommand);
                    pluginCommand.setTabCompleter(staffCommand);
                    pluginCommand.setPermission("craftersstaff.use");
                    break;
                }
                case "freeze": {
                    pluginCommand.setExecutor(new FreezeCommand(this, getConfigManager(), getStaffManager()));
                    pluginCommand.setPermission("craftersstaff.freeze");
                    break;
                }
                case "unfreeze": {
                    pluginCommand.setExecutor(new com.craftersstaff.plugin.commands.UnfreezeCommand(this, getConfigManager(), getStaffManager()));
                    pluginCommand.setPermission("craftersstaff.freeze");
                    break;
                }
                case "vanish": {
                    pluginCommand.setExecutor(new VanishCommand(this));
                    pluginCommand.setPermission("craftersstaff.vanish");
                    break;
                }
                case "clearchat": {
                    pluginCommand.setExecutor(new ClearChatCommand(this, getConfigManager()));
                    pluginCommand.setPermission("craftersstaff.clearchat");
                    break;
                }
                case "inspect": {
                    pluginCommand.setExecutor(new InspectCommand(this));
                    pluginCommand.setPermission("craftersstaff.inspect");
                    break;
                }
                case "invsee": {
                    pluginCommand.setExecutor(new InvSeeCommand(getConfigManager()));
                    pluginCommand.setPermission("craftersstaff.invsee");
                    break;
                }
                case "note": {
                    NoteCommand noteCommand = new NoteCommand(this);
                    pluginCommand.setExecutor(noteCommand);
                    pluginCommand.setTabCompleter(noteCommand);
                    pluginCommand.setPermission("craftersstaff.note");
                    break;
                }
                case "stafflist": {
                    pluginCommand.setExecutor(new StaffListCommand(this));
                    pluginCommand.setPermission("craftersstaff.list");
                    break;
                }
                case "staffchat": {
                    pluginCommand.setExecutor(new StaffChatCommand(this));
                    pluginCommand.setPermission("craftersstaff.chat");
                    break;
                }
                case "freezerchat": {
                    pluginCommand.setExecutor(new FreezerChatCommand(this, getConfigManager()));
                    pluginCommand.setPermission("craftersstaff.freezerchat");
                    break;
                }
                case "craftersstaff": {
                    java.util.function.Consumer<org.bukkit.command.CommandSender> nameChangeNotifier = sender -> checkCommandNameChanges(sender);
                    String version = PluginInfo.version(this);
                    CraftersStaffCommand craftersStaffCommand = new CraftersStaffCommand(getConfigManager(), getStaffManager(), nameChangeNotifier, version);
                    pluginCommand.setExecutor(craftersStaffCommand);
                    pluginCommand.setTabCompleter(craftersStaffCommand);
                    pluginCommand.setPermission("craftersstaff.help");
                    break;
                }
                case "report": {
                    ReportCommand reportCommand = new ReportCommand(this);
                    pluginCommand.setExecutor(reportCommand);
                    pluginCommand.setTabCompleter(reportCommand);
                    getServer().getPluginManager().registerEvents(reportCommand, this);
                    break;
                }

                default:
                    ConsoleUtil.warn(this, "Unknown command key in commands.yml: " + key);
                    continue;
            }

            String name = getConfigManager().getConfig("commands").getString(key + ".name", key);
            if (!"report".equals(key)) {
                pluginCommand.setPermissionMessage(getConfigManager().getMessage("general.no-permission"));
            }
            initialCommandNames.put(key, name.toLowerCase());
            commandMap.register(PluginInfo.name(this).toLowerCase(), pluginCommand);
        }
    }

    private CommandMap getServerCommandMap() {
        try {
            java.lang.reflect.Method method = getServer().getClass().getMethod("getCommandMap");
            method.setAccessible(true);
            return (CommandMap) method.invoke(getServer());
        } catch (Exception e) {
            ConsoleUtil.error(this, "Failed to access CommandMap: " + e.getMessage());
            return null;
        }
    }

    private PluginCommand createPluginCommand(String name) {
        try {
            java.lang.reflect.Constructor<PluginCommand> constructor = PluginCommand.class.getDeclaredConstructor(String.class, org.bukkit.plugin.Plugin.class);
            constructor.setAccessible(true);
            return constructor.newInstance(name, this);
        } catch (Exception e) {
            ConsoleUtil.error(this, "Failed to create PluginCommand for " + name + ": " + e.getMessage());
            return null;
        }
    }

    private void registerEvents() {
        getServer().getPluginManager().registerEvents(new PlayerListener(this), this);
        getServer().getPluginManager().registerEvents(new FreezeListener(this), this);
        getServer().getPluginManager().registerEvents(new VanishListener(this), this);
        getServer().getPluginManager().registerEvents(new StaffMenuListener(this), this);
        getServer().getPluginManager().registerEvents(new StaffModeListener(this), this);
        getServer().getPluginManager().registerEvents(new StaffGuardListener(this), this);
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getServer().getPluginManager().registerEvents(new MiningListener(this), this);

        // Inyectar y registrar MultiverseListener (NookureStaff DI)
        getServer().getPluginManager().registerEvents(injector.getInstance(MultiverseListener.class), this);
    }

    private void startTasks() {
        // Start Action Bar Task (every 2 ticks, synchronous)
        new ActionBarTask(this).runTaskTimer(this, 0L, 2L);

        // Low TPS is sampled by TPSManager, which picks its interval from the alert block the
        // operator enabled; the threshold and the cooldown live in gate-core-rust.

        // TÃ¢che de sauvegarde automatique toutes les 5 minutes
        new BukkitRunnable() {
            @Override
            public void run() {
                if (getStaffManager() != null) {
                    getStaffManager().saveAll();
                }
            }
        }.runTaskTimerAsynchronously(this, 6000L, 6000L);

        // Refresh CraftersStaff internal telemetry status inside CraftersGate every 5 minutes
        new BukkitRunnable() {
            @Override
            public void run() {
                StaffGate gate = staffGate;
                if (gate != null) {
                    gate.reportTelemetryStatus();
                }
            }
        }.runTaskTimerAsynchronously(this, 6000L, 6000L);

        // Tâche de nettoyage toutes les heures
        new BukkitRunnable() {
            @Override
            public void run() {
                RecordsClient client = records;
                if (client == null || !client.isReady()) {
                    return;
                }
                long cutoff = System.currentTimeMillis()
                        - java.util.concurrent.TimeUnit.DAYS.toMillis(30L);
                client.purgeLogs(cutoff).exceptionally(failure -> {
                    ConsoleUtil.debug(CraftersStaffPlugin.this,
                            "Could not purge old log lines: " + failure.getMessage());
                    return null;
                });
            }
        }.runTaskTimer(this, 72000L, 72000L);
    }

    public static CraftersStaffPlugin getInstance() {
        return instance;
    }

    /**
     * Connects to CraftersGate and registers the Staff effect handlers.
     *
     * @return {@code false} when the plugin must not continue; it has already been disabled and
     *         the reason is in the console.
     */
    private boolean connectGateBridge() {
        StaffGate gate = StaffGate.connect(this, getConfigManager(), localState);
        if (gate == null) {
            getServer().getPluginManager().disablePlugin(this);
            return false;
        }
        staffGate = gate;
        records = new RecordsClient(this, gate);
        if (!isBrandingEnabled()) {
            // The frame below prints the same handshake; without it, log the connection here.
            ConsoleUtil.phase(this, "Gate", "Connected to " + gate.coreGreeting());
        }

        StaffActuator actuator = new StaffActuator(this, getLogger());
        StaffEffectHandlers.registerAll(actuator, this, getConfigManager());
        gate.attach(actuator);
        gate.configure();

        // The staff-mode rules and the loadout live in config.yml and items.yml, which only the
        // satellite can read. Until they arrive the core keeps conservative defaults.
        getStaffManager().pushModeConfig();
        getStaffManager().pushAlertConfig();
        return true;
    }

    /**
     * Opens the records pool with the credentials in {@code config.yml} and imports any legacy
     * YAML left by the previous build.
     *
     * <p>A failure is logged and the plugin keeps running: staff mode, vanish and freeze never
     * needed a database, and pretending otherwise would take a working server offline because
     * MySQL is down.</p>
     */
    private void openRecordsStore() {
        StoreSettings settings = StoreSettings.from(getConfigManager().getConfig("config"), getDataFolder());
        RecordsClient.Reply reply = records.configure(settings);
        if (!reply.allowed()) {
            ConsoleUtil.error(this, "The records store could not open (" + reply.code() + "): "
                    + reply.detail());
            ConsoleUtil.warn(this, "Reports, notes and the audit log are unavailable until "
                    + "config.yml points at a reachable database.");
            return;
        }
        try {
            RecordsWire.Health health = reply.require(
                    com.craftersgate.api.wire.GateWire.RecordsEffect.HEALTH, RecordsWire::health);
            ConsoleUtil.phase(this, "Store", "Records ready - " + health.detail());
        } catch (RuntimeException malformed) {
            ConsoleUtil.warn(this, "The core opened the store but the answer was unreadable: "
                    + malformed.getMessage());
        }
        new RecordsMigrator(this).run();
    }

    /** The bridge to gate-core-rust. {@code null} before enable and after disable. */
    public StaffGate getStaffGate() {
        return staffGate;
    }

    /**
     * The records client, which owns reports, notes, the audit log and the persisted staff state.
     *
     * <p>{@code null} until the bridge is connected, so every caller in the plugin runs after
     * {@link #connectGateBridge()} has succeeded.</p>
     */
    public RecordsClient getRecords() {
        return records;
    }

    /** Read-only mirror of the core state, fed by {@code STATE} effects only. */
    public StaffLocalState getLocalState() {
        return localState;
    }

    public void onProxyHandshakeConfirmed() {
        environmentType = EnvironmentType.PROXY_BACKEND;
        EnvironmentDetector.setProxyDetected(true);
    }

    private void scheduleProxyHandshakeFallback() {
        if (environmentType == EnvironmentType.STANDALONE) {
            return;
        }
        boolean explicitProxy = getConfigManager() != null
                && getConfigManager().getConfig("config").getBoolean("network.proxy-mode", false);
        if (explicitProxy) {
            return;
        }
        // Check on attempt 1 (1s) and attempt 2 (2s): if no proxy response is heard, activate STANDALONE.
        getServer().getScheduler().runTaskLater(this, () -> {
            if (staffNetworkMessageListener != null && staffNetworkMessageListener.hasHeardProxy()) {
                return;
            }
            getServer().getScheduler().runTaskLater(this, () -> {
                if (staffNetworkMessageListener != null && staffNetworkMessageListener.hasHeardProxy()) {
                    return;
                }
                environmentType = EnvironmentType.STANDALONE;
                EnvironmentDetector.setProxyDetected(false);
                ConsoleUtil.info(this, "No proxy response detected after 2 attempts. Activated STANDALONE mode.");
            }, 20L);
        }, 20L);
    }

    public StaffManager getStaffManager() {
        return injector.getInstance(StaffManager.class);
    }

    public AlertManager getAlertManager() {
        return injector.getInstance(AlertManager.class);
    }

    public ConfigManager getConfigManager() {
        return injector.getInstance(ConfigManager.class);
    }

    public TPSManager getTPSManager() {
        return injector.getInstance(TPSManager.class);
    }

    public DependencyManager getDependencyManager() {
        return injector.getInstance(DependencyManager.class);
    }

    public StaffNetworkMessageListener getStaffNetworkMessageListener() {
        return staffNetworkMessageListener;
    }

    public PlaceholderHook getPlaceholderHook() {
        return injector.getInstance(PlaceholderHook.class);
    }

    public EnvironmentType getEnvironmentType() {
        return environmentType;
    }
    
    public NoteManager getNoteManager() {
        return injector.getInstance(NoteManager.class);
    }

    public ReportManager getReportManager() {
        return injector.getInstance(ReportManager.class);
    }

    public UpdateChecker getUpdateChecker() {
        return injector.getInstance(UpdateChecker.class);
    }

    /**
     * Returns the Crafters Synergy API instance.
     * External plugins should prefer using Bukkit's ServicesManager instead of this getter.
     */
    public com.craftersstaff.api.synergy.CraftersStaffSynergyAPI getSynergyAPI() {
        return synergyAPI;
    }

    public void handleStaffCountResponse(String serverName, int serverCount, int proxyCount) {
        if (proxyCount >= 0) {
            this.proxyStaffCount = proxyCount;
        }

        if (serverName != null && !serverName.isEmpty() && serverCount >= 0) {
            serverStaffCounts.put(serverName.toLowerCase(Locale.ROOT), serverCount);
        }
    }

    public void requestStaffCount(String targetServerName) {
        if (staffGate == null || environmentType == EnvironmentType.STANDALONE || !EnvironmentDetector.isProxyDetected()) {
            return;
        }
        if (environmentType == EnvironmentType.PROXY) {
            return;
        }

        if (Bukkit.getOnlinePlayers().isEmpty()) {
            return;
        }

        Player player = Bukkit.getOnlinePlayers().iterator().next();
        if (player == null || !player.isOnline()) {
            return;
        }

        String configServerName = getConfigManager() != null ? getConfigManager().getConfig("config").getString("settings.server-name", Bukkit.getServer().getName()) : Bukkit.getServer().getName();
        String currentServer = configServerName != null && !configServerName.isEmpty() ? configServerName : Bukkit.getServer().getName();

        try {
            ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(byteOut);
            out.writeUTF("STAFF_COUNT_REQUEST");
            out.writeUTF(currentServer);
            out.writeUTF(targetServerName != null ? targetServerName : "");
            player.sendPluginMessage(this, "craftersstaff:main", byteOut.toByteArray());
        } catch (IOException ignored) {
        }
    }

    public int getProxyStaffCount() {
        return Math.max(proxyStaffCount, 0);
    }

    public int getServerStaffCount(String serverName) {
        if (serverName == null || serverName.isEmpty()) {
            String configServerName = getConfigManager() != null ? getConfigManager().getConfig("config").getString("settings.server-name", Bukkit.getServer().getName()) : Bukkit.getServer().getName();
            String currentServer = configServerName != null && !configServerName.isEmpty() ? configServerName : Bukkit.getServer().getName();
            return serverStaffCounts.getOrDefault(currentServer.toLowerCase(Locale.ROOT), 0);
        }

        return serverStaffCounts.getOrDefault(serverName.toLowerCase(Locale.ROOT), 0);
    }

    /**
     * Records the version this server last started with.
     *
     * <p>The marker lives in its own file on purpose. Writing it back into {@code config.yml}
     * forced a {@code saveConfig()}, and Bukkit serialises the whole file on save: every comment,
     * every blank line and the section order were lost on first start, which is why older builds
     * ended up with a flattened configuration.</p>
     */
    private void runMigrations() {
        String currentVersion = PluginInfo.version(this);
        String previousVersion = readVersionMarker();

        if (!currentVersion.equalsIgnoreCase(previousVersion)) {
            ConsoleUtil.debug(this, "Running migrations from " + previousVersion + " to " + currentVersion);
            writeVersionMarker(currentVersion);
        }
    }

    /** Value used when {@code version.txt} is absent or unreadable. */
    private static final String UNKNOWN_VERSION = "0.0.0";

    /**
     * Reads the version recorded in {@code version.txt}.
     *
     * <p>The file is a small keyed block rather than a bare number, so it can grow siblings
     * later without a grammar change:</p>
     *
     * <pre>
     * Plugins version:
     * version: 3.0
     * </pre>
     *
     * <p>The bare {@code 3.0} written by older builds is still understood: without that fallback
     * every server that upgrades would read an empty marker and re-run its migrations.</p>
     */
    private String readVersionMarker() {
        File marker = new File(getDataFolder(), "version.txt");
        if (!marker.isFile()) {
            return UNKNOWN_VERSION;
        }
        try {
            return parseVersionMarker(Files.readString(marker.toPath(), StandardCharsets.UTF_8));
        } catch (IOException unreadable) {
            return UNKNOWN_VERSION;
        }
    }

    /** Extracts the version from either the keyed block or the legacy bare value. */
    private static String parseVersionMarker(String content) {
        if (content == null || content.isBlank()) {
            return UNKNOWN_VERSION;
        }

        for (String line : content.split("\\R")) {
            String trimmed = line.trim();
            int colon = trimmed.indexOf(':');
            if (colon <= 0) {
                continue;
            }
            if (!"version".equalsIgnoreCase(trimmed.substring(0, colon).trim())) {
                continue;
            }
            String value = trimmed.substring(colon + 1).trim();
            if (!value.isEmpty()) {
                return value;
            }
        }

        // Legacy marker: the file held nothing but the version string.
        String bare = content.trim();
        return bare.isEmpty() || bare.contains(":") ? UNKNOWN_VERSION : bare;
    }

    private void writeVersionMarker(String version) {
        File marker = new File(getDataFolder(), "version.txt");
        try {
            if (!getDataFolder().exists() && !getDataFolder().mkdirs()) {
                return;
            }
            String content = "Plugins version:" + System.lineSeparator()
                    + "version: " + version + System.lineSeparator();
            Files.writeString(marker.toPath(), content, StandardCharsets.UTF_8);
        } catch (IOException unwritable) {
            ConsoleUtil.warn(this, "Could not write version.txt: " + unwritable.getMessage());
        }
    }

    /**
     * The version this installation reports, read from {@code version.txt}.
     *
     * <p>The update checker compares against this value on purpose: the marker is what the
     * operator sees on disk, so an admin who edits it is asking for a re-check, while
     * {@code plugin.yml} only ever carries what the JAR was built with.</p>
     */
    public String getLocalVersion() {
        String recorded = readVersionMarker();
        return UNKNOWN_VERSION.equals(recorded) ? PluginInfo.version(this) : recorded;
    }

    private boolean isDebugEnabled() {
        try {
            return getConfigManager() != null && getConfigManager().getConfig("config").getBoolean("settings.debug", false);
        } catch (Exception e) {
            return false;
        }
    }

    private boolean isBrandingEnabled() {
        try {
            return getConfigManager() != null && getConfigManager().getConfig("config").getBoolean("settings.startup-branding.enabled", true);
        } catch (Exception e) {
            return true;
        }
    }

    public void checkCommandNameChanges(CommandSender sender) {
        FileConfiguration commandsConfig = getConfigManager().getConfig("commands");
        if (commandsConfig == null) {
            return;
        }

        ConfigurationSection commandsSection = commandsConfig.getConfigurationSection("commands");
        if (commandsSection == null) {
            return;
        }

        boolean changed = false;

        for (String key : commandsSection.getKeys(false)) {
            ConfigurationSection section = commandsSection.getConfigurationSection(key);
            if (section == null) {
                continue;
            }

            String initialName = initialCommandNames.get(key);
            String currentName = section.getString("name");

            if (initialName != null && currentName != null && !initialName.equalsIgnoreCase(currentName)) {
                changed = true;
                break;
            }
        }

        if (changed) {
            sender.sendMessage(getConfigManager().getMessage("general.command-restart-required"));
        }
    }

    private void createProxyConfig() {
        java.io.File proxyFile = new java.io.File(getDataFolder(), "proxy-config.yml");
        if (proxyFile.exists()) {
            if (isDebugEnabled()) {
                ConsoleUtil.debug(this, "proxy-config.yml already exists, skipping generation.");
            }
            return;
        }

        org.bukkit.configuration.file.YamlConfiguration yaml = new org.bukkit.configuration.file.YamlConfiguration();

        yaml.set("global-chat.enabled", true);
        yaml.set("global-chat.channel", "craftersstaff:main");

        yaml.set("sync-vanish.enabled", true);

        yaml.set("database.type", "MYSQL");
        yaml.set("database.mysql.host", "localhost");
        yaml.set("database.mysql.port", 3306);
        yaml.set("database.mysql.database", "craftersstaff");
        yaml.set("database.mysql.username", "root");
        yaml.set("database.mysql.password", "");
        yaml.set("database.mysql.use-ssl", false);

        try {
            yaml.save(proxyFile);
            ConsoleUtil.info(this, "proxy-config.yml generated for proxy environment.");
        } catch (Exception e) {
            ConsoleUtil.error(this, "Failed to generate proxy-config.yml: " + e.getMessage());
        }
    }

    /**
     * Prints the startup frame.
     *
     * <p>Plain ASCII only: the box-drawing banner this replaces arrived as garbage on consoles that
     * decode the log as latin-1. Every row is a label/value pair, so a restart reads as a checklist
     * and two boots differ in one column.</p>
     */
    private void sendStartupBranding(long startedAt) {
        if (!isBrandingEnabled()) {
            // The frame would print this handshake; with branding off it is logged here instead.
            ConsoleUtil.phase(this, "Gate", "Connected to " + staffGate.coreGreeting());
            ConsoleUtil.info(this, "Enabled - vanish, freeze and staff mode are served by the core.");
            return;
        }

        String envLabel;
        String envColor;

        switch (environmentType) {
            case PROXY:
                envLabel = "PROXY";
                envColor = "&6";
                break;
            case PROXY_BACKEND:
                envLabel = "PROXY_BACKEND";
                envColor = "&b";
                break;
            case STANDALONE:
            default:
                envLabel = "STANDALONE";
                envColor = "&a";
                break;
        }

        String dbStatus;
        RecordsClient client = records;
        if (client == null || client.settings() == null) {
            dbStatus = "&7not configured";
        } else if (!client.isReady()) {
            dbStatus = "&cunreachable";
        } else {
            dbStatus = "&a" + client.settings().describe();
        }

        String webMode = EnvironmentDetector.shouldSendWebDirectly() ? "DIRECT" : "PROXY_RELAY";

        ConsoleUtil.rule(this);
        ConsoleUtil.brand(this, "CRAFTERSSTAFF", PluginInfo.version(this));
        ConsoleUtil.tagline(this, "Moderation suite for the Crafters ecosystem &8- &7Crafters Development Intellectual Property");
        ConsoleUtil.rule(this);
        ConsoleUtil.field(this, "Environment", envColor + envLabel
                + "&7 on &f" + Bukkit.getName() + " " + serverVersion());
        ConsoleUtil.field(this, "Gate core", "&a" + staffGate.coreGreeting());
        ConsoleUtil.field(this, "Database", dbStatus);
        ConsoleUtil.field(this, "Web mode", "&f" + webMode);
        ConsoleUtil.ready(this, (System.nanoTime() - startedAt) / 1_000_000L + " ms");
    }

    /** {@code git-Paper-499 (MC: 1.20.4)} -> {@code 1.20.4}: the part an admin compares. */
    private String serverVersion() {
        String bukkit = Bukkit.getBukkitVersion();
        int dash = bukkit.indexOf('-');
        return dash > 0 ? bukkit.substring(0, dash) : bukkit;
    }

    public void sendStatePluginMessage(Player player, String state, boolean enabled) {
        syncStaffState(player);
    }

    public void syncStaffState(Player player) {
        if (player == null || !player.isOnline()) return;
        if (staffGate != null && EnvironmentDetector.isProxyDetected() && staffNetworkMessageListener != null) {
            staffNetworkMessageListener.sendStaffModeUpdate(player, getStaffManager() != null && getStaffManager().isInStaffMode(player));
        }
    }

    public void broadcastStaffMessage(String permission, String message, boolean includeConsole) {
        if (message == null || message.isEmpty()) {
            return;
        }

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (permission == null || permission.isEmpty() || online.hasPermission(permission)) {
                online.sendMessage(message);
            }
        }

        if (includeConsole) {
            Bukkit.getConsoleSender().sendMessage(message);
        }
    }
}
