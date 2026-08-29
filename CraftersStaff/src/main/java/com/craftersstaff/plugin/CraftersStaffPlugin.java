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
import com.craftersstaff.plugin.commands.api.CommandManager;
import com.craftersstaff.plugin.listeners.*;
import com.craftersstaff.plugin.network.StaffMessenger;
import com.craftersstaff.plugin.managers.*;
import com.craftersstaff.plugin.module.PluginModule;
import com.google.inject.Guice;
import com.google.inject.Injector;
import com.craftersstaff.plugin.tasks.ActionBarTask;
import com.craftersstaff.plugin.tasks.LagTask;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.EnvironmentDetector;
import com.craftersstaff.plugin.utils.EnvironmentType;
import com.craftersstaff.plugin.utils.PlaceholderHook;
import com.craftersstaff.plugin.utils.StaffNetworkMessageListener;
import com.craftersstaff.plugin.utils.UpdateChecker;
import com.craftersstaff.plugin.utils.ConsoleUtil;


import com.craftersstaff.proxy.shared.NetworkMessageManager;
import com.craftersstaff.proxy.shared.StaffModePersistence;
import com.craftersstaff.utils.MessageUtils;

import net.byteflux.libby.BukkitLibraryManager;
import net.byteflux.libby.Library;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
@SuppressWarnings("deprecation")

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
        // Load dependencies at runtime to keep jar size small
        ConsoleUtil.info(this, "Loading dependencies...");
        BukkitLibraryManager libraryManager = new BukkitLibraryManager(this);
        libraryManager.addMavenCentral();
        
        Library sqlite = Library.builder()
            .groupId("org.xerial")
            .artifactId("sqlite-jdbc")
            .version("3.46.0.0")
            .build();
            
        libraryManager.loadLibrary(sqlite);
        ConsoleUtil.info(this, "Dependencies loaded!");
    }

    @Override
    public void onEnable() {
        instance = this;
        
        // CrÃ©er le dossier de donnÃ©es
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        environmentType = EnvironmentDetector.detect();

        // Inicializar Guice Injector
        ConsoleUtil.info(this, "Inicializando InyecciÃ³n de Dependencias (Guice)...");
        injector = Guice.createInjector(new PluginModule(this));

        // Conectar AsyncHelper al DatabaseManager (circular dep-safe, post-init wiring)
        com.craftersstaff.plugin.utils.AsyncHelper asyncHelper = injector.getInstance(com.craftersstaff.plugin.utils.AsyncHelper.class);
        getDatabaseManager().setAsyncHelper(asyncHelper);

        // Initialize localized messages system
        MessageUtils.initialize(this);
        
        // Obtener managers clave inyectados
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
        // Delegate Channel Registration to our new Network Abstraction
        StaffMessenger messenger = injector.getInstance(StaffMessenger.class);
        messenger.registerChannels();
        
        // Incoming channel for Bukkit logic
        getServer().getMessenger().registerIncomingPluginChannel(this, "craftersstaff:main", staffNetworkMessageListener);
        // Fallback for legacy incoming
        getServer().getMessenger().registerIncomingPluginChannel(this, "BungeeCord", staffNetworkMessageListener);

        // Enregistrer les commandes
        registerCommands();

        // Enregistrer les Ã©vÃ©nements
        registerEvents();

        // Initialize Network Message Manager
        networkMessageManager = new NetworkMessageManager(this);
        ConsoleUtil.info(this, "Network Message Manager initialized");

        // Initialize Staff Mode Persistence
        staffModePersistence = new StaffModePersistence(this);
        ConsoleUtil.info(this, "Staff Mode Persistence initialized");

        // Start automatic tasks
        startTasks();

        // Initialize and register Crafters Synergy API
        synergyAPI = new com.craftersstaff.api.synergy.CraftersStaffSynergyManager(this);
        getServer().getServicesManager().register(
            com.craftersstaff.api.synergy.CraftersStaffSynergyAPI.class,
            synergyAPI,
            this,
            org.bukkit.plugin.ServicePriority.Normal
        );
        ConsoleUtil.info(this, "[Crafters Synergy] API registered and ready.");

        sendStartupBranding();
        ConsoleUtil.info(this, "CraftersStaff enabled successfully!");
    }

    @Override
    public void onDisable() {
        if (injector == null) return;
        
        // Sauvegarder les donnÃ©es
        if (getStaffManager() != null) {
            getStaffManager().saveAll();
        }

        // Fermer la connexion Ã  la base de donnÃ©es
        if (getDatabaseManager() != null) {
            getDatabaseManager().close();
        }

        // Desregistrar los canales
        StaffMessenger messenger = injector.getInstance(StaffMessenger.class);
        if (messenger != null) {
            messenger.unregisterChannels();
        }

        ConsoleUtil.info(this, "CraftersStaff disabled!");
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
            commandMap.register(getDescription().getName().toLowerCase(), pluginCommand);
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
                    pluginCommand.setExecutor(new FreezerChatCommand(getConfigManager(), getStaffManager()));
                    pluginCommand.setPermission("craftersstaff.freezerchat");
                    break;
                }
                case "craftersstaff": {
                    java.util.function.Consumer<org.bukkit.command.CommandSender> nameChangeNotifier = sender -> checkCommandNameChanges(sender);
                    String version = getDescription().getVersion();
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
            initialCommandNames.put(key, name.toLowerCase());
            commandMap.register(getDescription().getName().toLowerCase(), pluginCommand);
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
        getServer().getPluginManager().registerEvents(new ChatListener(this), this);
        getServer().getPluginManager().registerEvents(new MiningListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerActionsListener(this), this);
        
        // Inyectar y registrar MultiverseListener (NookureStaff DI)
        getServer().getPluginManager().registerEvents(injector.getInstance(MultiverseListener.class), this);
    }

    private void startTasks() {
        // Start Action Bar Task (every 2 ticks, synchronous)
        new ActionBarTask(this).runTaskTimer(this, 0L, 2L);

        // Start Lag Check Task (every check-interval defined in config, default 300s = 6000 ticks)
        long lagInterval = getConfig().getLong("features.alerts.lag.check-interval", 300) * 20L;
        new LagTask(this).runTaskTimer(this, lagInterval, lagInterval);

        // TÃ¢che de sauvegarde automatique toutes les 5 minutes
        new BukkitRunnable() {
            @Override
            public void run() {
                if (getStaffManager() != null) {
                    getStaffManager().saveAll();
                }
            }
        }.runTaskTimerAsynchronously(this, 6000L, 6000L);

        // TÃ¢che de nettoyage toutes les heures
        new BukkitRunnable() {
            @Override
            public void run() {
                if (getDatabaseManager() != null) {
                    getDatabaseManager().cleanOldData();
                }
            }
        }.runTaskTimerAsynchronously(this, 72000L, 72000L);
    }

    public static CraftersStaffPlugin getInstance() {
        return instance;
    }

    public DatabaseManager getDatabaseManager() {
        return injector.getInstance(DatabaseManager.class);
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

    private void runMigrations() {
        String currentVersion = getDescription().getVersion();
        String previousVersion = getConfig().getString("internal.last-version", "0.0.0");

        if (!currentVersion.equalsIgnoreCase(previousVersion)) {
            ConsoleUtil.debug(this, "Running migrations from " + previousVersion + " to " + currentVersion);

            getConfig().set("internal.last-version", currentVersion);
            saveConfig();
        }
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
            return getConfigManager() != null && getConfigManager().getConfig("config").getBoolean("general.startup-branding.enabled", true);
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

    private void sendStartupBranding() {
        if (!isBrandingEnabled()) {
            return;
        }

        String version = getDescription().getVersion();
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
        if (getDatabaseManager() == null) {
            dbStatus = "&7DATABASE NOT CONFIGURED";
        } else if (!getDatabaseManager().isConfigured()) {
            dbStatus = "&7DATABASE NOT CONFIGURED";
        } else if (getDatabaseManager().isConnected()) {
            dbStatus = "&aCONNECTED";
        } else {
            dbStatus = "&cCONNECTION ERROR";
        }

        String webMode = EnvironmentDetector.shouldSendWebDirectly() ? "DIRECT" : "PROXY_RELAY";

        org.bukkit.command.ConsoleCommandSender console = org.bukkit.Bukkit.getConsoleSender();
        console.sendMessage(ColorUtils.translate("&8--------------------------------------------------"));
        console.sendMessage(ColorUtils.translate("&6  â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•— â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•—  â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•— â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•—â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•—â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•— "));
        console.sendMessage(ColorUtils.translate("&6  â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•—â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•—â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•—â–ˆâ–ˆâ•”â•â•â•â•â•â•šâ•â•â–ˆâ–ˆâ•”â•â•â•â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•—"));
        console.sendMessage(ColorUtils.translate("&e  â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•”â•â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•”â•â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•‘â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•—   â–ˆâ–ˆâ•‘   â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•”â•"));
        console.sendMessage(ColorUtils.translate("&e  â–ˆâ–ˆâ•”â•â•â•â• â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•—â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•‘â•šâ•â•â•â•â–ˆâ–ˆâ•‘   â–ˆâ–ˆâ•‘   â–ˆâ–ˆâ•”â•â•â–ˆâ–ˆâ•—"));
        console.sendMessage(ColorUtils.translate("&6  â–ˆâ–ˆâ•‘     â–ˆâ–ˆâ•‘  â–ˆâ–ˆâ•‘â–ˆâ–ˆâ•‘  â–ˆâ–ˆâ•‘â–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ–ˆâ•‘   â–ˆâ–ˆâ•‘   â–ˆâ–ˆâ•‘  â–ˆâ–ˆâ•‘"));
        console.sendMessage(ColorUtils.translate("&6  â•šâ•â•     â•šâ•â•  â•šâ•â•â•šâ•â•  â•šâ•â•â•šâ•â•â•â•â•â•â•   â•šâ•â•   â•šâ•â•  â•šâ•â•"));
        console.sendMessage(ColorUtils.translate("&8                  CraftersStaff v" + version));
        console.sendMessage(ColorUtils.translate("&8--------------------------------------------------"));
        console.sendMessage(ColorUtils.translate("&7 Environment:&f " + envColor + envLabel));
        console.sendMessage(ColorUtils.translate("&7 Web Mode:&f " + webMode));
        console.sendMessage(ColorUtils.translate("&7 Database:&f " + dbStatus));
        console.sendMessage(ColorUtils.translate("&7 Credits:&f xUnknowns &7- &fThanks for using CraftersStaff"));
        console.sendMessage(ColorUtils.translate("&8--------------------------------------------------"));
    }

    public void sendStatePluginMessage(Player player, String state, boolean enabled) {
        syncStaffState(player);
    }

    public void syncStaffState(Player player) {
        if (player == null || !player.isOnline()) return;
        if (staffNetworkMessageListener != null) {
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
