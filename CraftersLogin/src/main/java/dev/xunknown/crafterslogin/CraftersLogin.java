package dev.xunknown.crafterslogin;

import dev.xunknown.crafterslogin.commands.*;
import dev.xunknown.crafterslogin.database.DatabaseFactory;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.listeners.*;
import dev.xunknown.crafterslogin.encryption.EncryptionBridge;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.managers.SpawnManager;
import dev.xunknown.crafterslogin.proxy.*;
import dev.xunknown.crafterslogin.updater.UpdateChecker;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import com.google.inject.Guice;
import com.google.inject.Injector;
import dev.xunknown.crafterslogin.inject.CraftersLoginModule;

/**
 * CraftersLogin Spigot Module
 * Velocity Modern Forwarding with HMAC validation
 */
public class CraftersLogin extends JavaPlugin {
    private static CraftersLogin instance;
    private DatabaseManager database;
    private MessageManager messageManager;
    private SessionManager sessionManager;
    private SpawnManager spawnManager;
    private dev.xunknown.crafterslogin.gui.SignLoginManager signLoginManager;
    private dev.xunknown.crafterslogin.services.MailerService mailerService;
    private dev.xunknown.crafterslogin.managers.RecoveryManager recoveryManager;
    private dev.xunknown.crafterslogin.managers.SecurityManager securityManager;
    private dev.xunknown.crafterslogin.managers.StaffSecurityManager staffSecurityManager;

    // Proxy detection components
    private ProxyValidator proxyValidator;
    private NetworkBridge networkBridge;
    private ProxySecurityListener proxySecurityListener;
    private dev.xunknown.crafterslogin.listeners.VelocityForwardingHandler velocityHandler;

    private EncryptionBridge encryptionBridge;
    private UpdateChecker updateChecker;

    private Injector injector;
    private dev.xunknown.crafterslogin.network.ProxyMessagingManager proxyMessagingManager;
    private dev.xunknown.crafterslogin.network.NetworkSessionManager networkSessionManager;
    private dev.xunknown.crafterslogin.integration.CloudflareWorkerBridge workerBridge;

    // Phase 1 External Services
    private dev.xunknown.crafterslogin.services.DiscordWebhookService discordService;
    private dev.xunknown.crafterslogin.services.HIBPService hibpService;
    
    // Phase 2 External Services
    private dev.xunknown.crafterslogin.services.IPSecurityService ipSecurityService;

    // Phase 3 2FA Service
    private dev.xunknown.crafterslogin.services.TwoFactorService twoFactorService;

    // Advanced Security Managers
    private dev.xunknown.crafterslogin.managers.AFKManager afkManager;
    private dev.xunknown.crafterslogin.managers.BruteForceManager bruteForceManager;
    private dev.xunknown.crafterslogin.managers.CaptchaManager captchaManager;

    // Crafters Synergy — CraftersStaff integration
    private dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook synergyHook;
    private final dev.xunknown.crafterslogin.hooks.SynergyStateStore synergyStateStore = new dev.xunknown.crafterslogin.hooks.SynergyStateStore();

    // Floodgate — Bedrock auto-login
    private dev.xunknown.crafterslogin.hooks.FloodgateHook floodgateHook;

    private final Map<UUID, Boolean> premiumAuthenticated = new HashMap<>();
    private final Map<UUID, Boolean> authenticatedPlayers = new HashMap<>();
    private final Set<UUID> pending2FA = ConcurrentHashMap.newKeySet();
    private final Map<UUID, org.bukkit.Location> playerLocations = new HashMap<>();

    // Premium users whose Login Success profile was rewritten by the ProtocolLib bridge.
    private final Set<String> premiumAuthenticatedByName = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        instance = this;
        dev.xunknown.crafterslogin.api.CraftersLoginAPI.init(this);
        getLogger().info("CraftersLogin v" + getDescription().getVersion() + " [SPIGOT MODE] - Enabling...");

        saveDefaultConfig();
        addMissingConfigKeys();

        if (!initDatabase()) {
            getLogger().severe("Failed to initialize database. Disabling plugin...");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // Initialize Guice Injector
        injector = Guice.createInjector(new CraftersLoginModule(this, database));

        messageManager = new MessageManager(this);

        sessionManager = new SessionManager(this);
        spawnManager = injector.getInstance(SpawnManager.class);
        signLoginManager = new dev.xunknown.crafterslogin.gui.SignLoginManager(this);
        mailerService = new dev.xunknown.crafterslogin.services.MailerService(this);
        recoveryManager = new dev.xunknown.crafterslogin.managers.RecoveryManager(this);
        securityManager = new dev.xunknown.crafterslogin.managers.SecurityManager(this);
        staffSecurityManager = injector.getInstance(dev.xunknown.crafterslogin.managers.StaffSecurityManager.class);

        // 1. Initialize proxy detection system early
        initializeProxyDetection();

        // Network Channels (Only initialize if proxy is required)
        networkSessionManager = injector.getInstance(dev.xunknown.crafterslogin.network.NetworkSessionManager.class);
        proxyMessagingManager = injector.getInstance(dev.xunknown.crafterslogin.network.ProxyMessagingManager.class);
        if (proxyValidator.getProxyMode().requiresProxy()) {
            proxyMessagingManager.registerChannels();
            getLogger().info("[Network] Proxy channels registered for " + proxyValidator.getProxyMode().name());
        } else {
            getLogger().info("[Network] Standalone mode: Proxy messaging channels disabled.");
        }

        // Initialize Services
        discordService = new dev.xunknown.crafterslogin.services.DiscordWebhookService(this);
        hibpService = new dev.xunknown.crafterslogin.services.HIBPService(this);
        ipSecurityService = new dev.xunknown.crafterslogin.services.IPSecurityService(this);
        twoFactorService = new dev.xunknown.crafterslogin.services.TwoFactorService(this);

        // Advanced Security Managers
        afkManager = new dev.xunknown.crafterslogin.managers.AFKManager(this);
        bruteForceManager = new dev.xunknown.crafterslogin.managers.BruteForceManager(this);
        captchaManager = new dev.xunknown.crafterslogin.managers.CaptchaManager(this);

        // The ProtocolLib bridge was removed because standalone online-mode encryption
        // requires injecting ciphers into the Netty channel, which FastLogin handles better.
        getLogger().info("FastLogin will be used for standalone premium authentication.");

        // FastLogin Hook (Only for STANDALONE mode)
        if (!proxyValidator.getProxyMode().requiresProxy() && Bukkit.getPluginManager().isPluginEnabled("FastLogin")) {
            getLogger().info("FastLogin detected! Hooking CraftersLogin...");
            try {
                org.bukkit.plugin.Plugin fastLoginPlugin = Bukkit.getPluginManager().getPlugin("FastLogin");
                if (fastLoginPlugin != null) {
                    Object core = fastLoginPlugin.getClass().getMethod("getCore").invoke(fastLoginPlugin);
                    Class<?> authPluginClass = Class.forName("com.github.games647.fastlogin.core.hooks.AuthPlugin");

                    Object hookProxy = java.lang.reflect.Proxy.newProxyInstance(
                        fastLoginPlugin.getClass().getClassLoader(),
                        new Class<?>[]{authPluginClass},
                        (proxy, method, args) -> {
                            if (method.getName().equals("forceLogin") || method.getName().equals("forceRegister")) {
                                org.bukkit.entity.Player player = (org.bukkit.entity.Player) args[0];
                                Bukkit.getScheduler().runTask(this, () -> {
                                    getSessionManager().createSession(player.getUniqueId(), player.getAddress().getAddress().getHostAddress());
                                    setAuthenticated(player.getUniqueId(), true);
                                    player.sendMessage(getMessageManager().getMessageNoPrefix("premium.auto-login"));
                                });
                                return true;
                            } else if (method.getName().equals("isRegistered")) {
                                String playerName = (String) args[0];
                                try {
                                    return getDatabase().getAccountByUsername(playerName).isPresent();
                                } catch (Exception ex) {
                                    return false;
                                }
                            }
                            return false;
                        }
                    );

                    core.getClass().getMethod("setAuthPluginHook", authPluginClass).invoke(core, hookProxy);
                    getLogger().info("Successfully hooked into FastLogin!");
                }
            } catch (Throwable e) {
                getLogger().warning("Failed to hook into FastLogin: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            }
        }

        // ---- Crafters Synergy: CraftersStaff integration ----
        initializeSynergy();

        // ---- Floodgate: Bedrock auto-login ----
        floodgateHook = new dev.xunknown.crafterslogin.hooks.FloodgateHook(this);
        floodgateHook.initialize();

        // Register Velocity Modern Forwarding Handler ONLY if Velocity proxy is detected
        if (proxyValidator.getProxyMode() == dev.xunknown.crafterslogin.proxy.ProxyMode.VELOCITY) {
            velocityHandler = new dev.xunknown.crafterslogin.listeners.VelocityForwardingHandler(this);
            velocityHandler.initialize(); // Must be called after proxyValidator.initialize()
            velocityHandler.register();
            getLogger().info("[Network] Velocity Forwarding Handler active.");
        }

        registerCommands();
        registerListeners();
        // Register the Synergy restore listener (separate from main listener bundle)
        if (synergyHook != null && synergyHook.isAvailable()) {
            Bukkit.getPluginManager().registerEvents(new dev.xunknown.crafterslogin.listeners.SynergyRestoreListener(this), this);
        }

        // Advanced Security Listeners
        Bukkit.getPluginManager().registerEvents(afkManager, this);
        Bukkit.getPluginManager().registerEvents(captchaManager, this);

        if (proxyValidator.getProxyMode().requiresProxy()) {
            getServer().getMessenger().registerIncomingPluginChannel(this, "crafterslogin:premium",
                new dev.xunknown.crafterslogin.listeners.VelocityMessageListener(this));
            getServer().getMessenger().registerOutgoingPluginChannel(this, "crafterslogin:premium");
        }

        startCleanupTask();

        // Cloudflare Worker relay is opt-in and sends periodic, sanitized snapshots only.
        workerBridge = new dev.xunknown.crafterslogin.integration.CloudflareWorkerBridge(this);
        workerBridge.start();

        // Register PlaceholderAPI expansion if PlaceholderAPI is installed
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            try {
                new dev.xunknown.crafterslogin.placeholders.CraftersLoginPlaceholderExpansion(this).register();
                getLogger().info("PlaceholderAPI expansion registered.");
            } catch (Exception e) {
                getLogger().log(Level.WARNING, "Failed to register PlaceholderAPI expansion", e);
            }
        }

        // Start Modrinth update checker
        updateChecker = new UpdateChecker(this);
        updateChecker.start();

        getLogger().info("CraftersLogin [SPIGOT] enabled successfully!");
    }

    /**
     * Initialize the Crafters Synergy bridge to CraftersStaff.
     *
     * Detection strategy:
     *  1. Check if CraftersStaff is enabled via PluginManager (soft-depend, no hard dep).
     *  2. If detected, build a CraftersStaffSynergyHook with the internal shared secret.
     *  3. The hook itself calls detectAvailability() via ServicesManager on construction.
     */
    private void initializeSynergy() {
        if (Bukkit.getPluginManager().isPluginEnabled("CraftersStaff")) {
            // The secret must match CraftersStaff's config.yml synergy.secret-key
            final String secret = "CY-a8F9q2L7xK4mP1wV9zN3bT6vY0cS5dH8jR2eM4kQ7uX1pG9zA3cC5vB8nM2kW7e";
            synergyHook = new dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook(secret);
            if (synergyHook.isAvailable()) {
                getLogger().info("[Crafters Synergy] CraftersStaff detected — StaffMode/Vanish bridge ACTIVE.");
            } else {
                getLogger().warning("[Crafters Synergy] CraftersStaff is installed but its Synergy API is not available." +
                    " Ensure the secret-key in CraftersStaff config.yml matches.");
            }
        } else {
            getLogger().info("[Crafters Synergy] CraftersStaff not detected — bridge DISABLED.");
        }
    }

    /**
     * Initialize the proxy detection system
     * Auto-detects proxy configuration from paper-global.yml and spigot.yml
     */
    private void initializeProxyDetection() {
        // Initialize proxy validator (auto-detects from server config files)
        proxyValidator = new ProxyValidator(this);
        proxyValidator.initialize();

        // Initialize network bridge for plugin messaging
        networkBridge = new NetworkBridge(this, proxyValidator);
        networkBridge.initialize();

        // NOTE: ProxySecurityListener is registered AFTER VelocityForwardingHandler in onEnable()
        // This ensures velocity messages are processed before login validation checks
        proxySecurityListener = new ProxySecurityListener(this, proxyValidator, networkBridge);
    }

    @Override
    public void onDisable() {
        if (workerBridge != null) {
            workerBridge.stop();
            workerBridge = null;
        }

        // Shutdown network session tracking
        if (networkSessionManager != null) {
            networkSessionManager.shutdown();
        }
        // Cleanup proxy detection components
        if (networkBridge != null) {
            networkBridge.shutdown();
        }
        if (proxySecurityListener != null) {
            proxySecurityListener.unregister();
        }
        if (encryptionBridge != null) {
            try { encryptionBridge.disable(); } catch (Exception ignored) {}
        }

        getLogger().info("CraftersLogin disabled.");
    }

    /**
     * Get the proxy validator instance
     */
    public ProxyValidator getProxyValidator() {
        return proxyValidator;
    }

    /**
     * Get the network bridge instance
     */
    public NetworkBridge getNetworkBridge() {
        return networkBridge;
    }

    /**
     * Get the Floodgate hook instance (Bedrock auto-login)
     */
    public dev.xunknown.crafterslogin.hooks.FloodgateHook getFloodgateHook() {
        return floodgateHook;
    }

    private boolean initDatabase() {
        try {
            database = DatabaseFactory.createDatabase(this);
            database.connect();
            database.createTables();
            getLogger().info("Database initialized successfully");
            return true;
        } catch (Exception e) {
            getLogger().severe("Failed to initialize database: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private void registerCommands() {
        EmptyTabCompleter emptyTabCompleter = new EmptyTabCompleter();

        getCommand("crafterslogin").setExecutor(new AdminCommand(this));
        getCommand("crafterslogin").setTabCompleter(new CraftersLoginTabCompleter(this));
        
        getCommand("register").setExecutor(new RegisterCommand(this));
        getCommand("register").setTabCompleter(emptyTabCompleter);
        
        getCommand("login").setExecutor(new LoginCommand(this));
        getCommand("login").setTabCompleter(emptyTabCompleter);
        
        getCommand("changepassword").setExecutor(new ChangePasswordCommand(this));
        getCommand("changepassword").setTabCompleter(emptyTabCompleter);
        
        getCommand("unregister").setExecutor(new UnregisterCommand(this));
        getCommand("unregister").setTabCompleter(emptyTabCompleter);

        // Register 2FA command
        dev.xunknown.crafterslogin.commands.TwoFactorCommand twoFactorCmd = new dev.xunknown.crafterslogin.commands.TwoFactorCommand(this);
        getCommand("2fa").setExecutor(twoFactorCmd);
        getCommand("2fa").setTabCompleter(twoFactorCmd);
        
        dev.xunknown.crafterslogin.commands.RecoveryCommand recoveryCmd = new dev.xunknown.crafterslogin.commands.RecoveryCommand(this);
        getCommand("recovery").setExecutor(recoveryCmd);
        getCommand("recovery").setTabCompleter(recoveryCmd);
        
        // Register security answer commands
        dev.xunknown.crafterslogin.commands.SecurityAnswerCommand securityAnswerCommand = new dev.xunknown.crafterslogin.commands.SecurityAnswerCommand(this);
        getCommand("securityanswer").setExecutor(securityAnswerCommand);
        getCommand("securityanswer").setTabCompleter(emptyTabCompleter);
        getCommand("setsecurityanswer").setExecutor(securityAnswerCommand);
        getCommand("setsecurityanswer").setTabCompleter(emptyTabCompleter);

        getCommand("premium").setExecutor(new PremiumCommand(this));
        getCommand("premium").setTabCompleter(emptyTabCompleter);
        getCommand("offline").setExecutor(new OfflineCommand(this));
        getCommand("offline").setTabCompleter(emptyTabCompleter);

        getLogger().info("Registered all commands");
    }

    private void registerListeners() {
        // Register player join listener
        getServer().getPluginManager().registerEvents(new PlayerJoinListener(this), this);

        // Register quit listener
        getServer().getPluginManager().registerEvents(new PlayerQuitListener(this), this);

        // Register pre-auth restriction listeners
        getServer().getPluginManager().registerEvents(new PlayerCommandListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerMoveListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerInteractListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerDropListener(this), this);
        getServer().getPluginManager().registerEvents(new PlayerPickupListener(this), this);
        getServer().getPluginManager().registerEvents(new InventoryListener(this), this);

        // Phase 1 External Services listeners
        getServer().getPluginManager().registerEvents(new dev.xunknown.crafterslogin.listeners.DiscordEventListener(this, discordService), this);

        // Phase 2 External Services listeners
        getServer().getPluginManager().registerEvents(new dev.xunknown.crafterslogin.listeners.SecurityPreLoginListener(this, ipSecurityService), this);
        getServer().getPluginManager().registerEvents(new dev.xunknown.crafterslogin.listeners.PlayerRespawnListener(this), this);

        // Note: Plugin messaging channels are already registered in NetworkBridge.initialize()

        getLogger().info("Registered all event listeners");
    }

    private void startCleanupTask() {
        // Run cleanup every 5 minutes to remove expired sessions and data
        long interval = 20L * 60L * 5L; // 5 minutes in ticks (20 ticks per second)

        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    // Clean up expired sessions from database
                    if (sessionManager != null) {
                        sessionManager.cleanupExpiredSessions();
                    }

                    // Clean up stale authentication data from memory
                    // (players who are no longer online)
                    for (UUID uuid : new HashMap<>(authenticatedPlayers).keySet()) {
                        Player player = getServer().getPlayer(uuid);
                        if (player == null || !player.isOnline()) {
                            authenticatedPlayers.remove(uuid);
                            premiumAuthenticated.remove(uuid);
                            playerLocations.remove(uuid);
                        }
                    }

                    getLogger().fine("Cleanup task completed");
                } catch (Exception e) {
                    getLogger().warning("Error during cleanup task: " + e.getMessage());
                }
            }
        }.runTaskTimer(this, interval, interval);

        getLogger().info("Cleanup task started (runs every 5 minutes)");
    }

    /**
     * Adds missing config keys without overwriting existing user values.
     * Called on every startup to ensure all options are present after updates.
     */
    private void addMissingConfigKeys() {
        boolean modified = false;

        // Database migration target (added in 2.1)
        if (!getConfig().contains("database.migration-target.type")) {
            getConfig().set("database.migration-target.type", "mysql");
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.h2.file")) {
            getConfig().set("database.migration-target.h2.file", "migration/crafterslogin");
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.host")) {
            getConfig().set("database.migration-target.mysql.host", "localhost");
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.port")) {
            getConfig().set("database.migration-target.mysql.port", 3306);
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.name")) {
            getConfig().set("database.migration-target.mysql.name", "crafterslogin");
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.username")) {
            getConfig().set("database.migration-target.mysql.username", "root");
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.password")) {
            getConfig().set("database.migration-target.mysql.password", "");
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.useSSL")) {
            getConfig().set("database.migration-target.mysql.useSSL", false);
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.pool.maximum-pool-size")) {
            getConfig().set("database.migration-target.mysql.pool.maximum-pool-size", 10);
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.pool.minimum-idle")) {
            getConfig().set("database.migration-target.mysql.pool.minimum-idle", 5);
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.pool.maximum-lifetime")) {
            getConfig().set("database.migration-target.mysql.pool.maximum-lifetime", 1800000);
            modified = true;
        }
        if (!getConfig().contains("database.migration-target.mysql.pool.connection-timeout")) {
            getConfig().set("database.migration-target.mysql.pool.connection-timeout", 5000);
            modified = true;
        }

        // New security options (added in 2.1)
        if (!getConfig().contains("security.enable-login-timeout")) {
            getConfig().set("security.enable-login-timeout", true);
            modified = true;
        }
        if (!getConfig().contains("security.max-concurrent-per-ip")) {
            getConfig().set("security.max-concurrent-per-ip", 0);
            modified = true;
        }
        if (!getConfig().contains("security.block-pwned-passwords")) {
            getConfig().set("security.block-pwned-passwords", true);
            modified = true;
        }

        // Discord Webhooks (added in 2.1)
        if (!getConfig().contains("discord.enabled")) {
            getConfig().set("discord.enabled", false);
            getConfig().set("discord.webhook-url", "");
            getConfig().set("discord.events.register", true);
            getConfig().set("discord.events.login", false);
            getConfig().set("discord.events.failed-login", true);
            modified = true;
        }

        // IP Security (added in 2.1)
        if (!getConfig().contains("security.anti-vpn.enabled")) {
            getConfig().set("security.anti-vpn.enabled", false);
            getConfig().set("security.anti-vpn.api-key", "");
            getConfig().set("security.anti-vpn.kick-message", "&cVPNs and Proxies are not allowed on this server.\n&ePlease disable your VPN and try again.");
            modified = true;
        }
        if (!getConfig().contains("security.geo-ip.enabled")) {
            getConfig().set("security.geo-ip.enabled", false);
            getConfig().set("security.geo-ip.blocked-countries", java.util.Arrays.asList("RU", "CN"));
            getConfig().set("security.geo-ip.kick-message", "&cConnections from your country are currently restricted for security reasons.");
            modified = true;
        }

        // Cloudflare Worker relay integration
        if (!getConfig().contains("worker.enabled")) {
            getConfig().set("worker.enabled", false);
            getConfig().set("worker.url", "https://crafterslogin.ripdeath56.workers.dev");
            getConfig().set("worker.server-id", "survival-01");
            getConfig().set("worker.server-secret", "");
            getConfig().set("worker.snapshot-interval-seconds", 300);
            modified = true;
        }

        // Updates configuration (added in 2.1)
        if (!getConfig().contains("updates.enable")) {
            getConfig().set("updates.enable", true);
            modified = true;
        }
        if (!getConfig().contains("updates.notify-staff")) {
            getConfig().set("updates.notify-staff", true);
            modified = true;
        }
        if (!getConfig().contains("updates.check-interval")) {
            getConfig().set("updates.check-interval", 60);
            modified = true;
        }
        if (!getConfig().contains("updates.modrinth-project")) {
            getConfig().set("updates.modrinth-project", "1ttKrKwS");
            modified = true;
        }

        if (modified) {
            saveConfig();
        }
    }

    public static CraftersLogin getInstance() { return instance; }
    public DatabaseManager getDatabase() { return database; }
    public MessageManager getMessageManager() { return messageManager; }
    public SessionManager getSessionManager() { return sessionManager; }
    public SpawnManager getSpawnManager() {
        return spawnManager;
    }

    public dev.xunknown.crafterslogin.gui.SignLoginManager getSignLoginManager() { return signLoginManager; }
    
    public dev.xunknown.crafterslogin.services.MailerService getMailerService() {
        return mailerService;
    }
    
    public dev.xunknown.crafterslogin.managers.RecoveryManager getRecoveryManager() {
        return recoveryManager;
    }
    public dev.xunknown.crafterslogin.managers.SecurityManager getSecurityManager() { return securityManager; }
    public dev.xunknown.crafterslogin.managers.StaffSecurityManager getStaffSecurityManager() { return staffSecurityManager; }
    public UpdateChecker getUpdateChecker() { return updateChecker; }
    public dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook getSynergyHook() { return synergyHook; }
    public dev.xunknown.crafterslogin.hooks.SynergyStateStore getSynergyStateStore() { return synergyStateStore; }
    public dev.xunknown.crafterslogin.network.NetworkSessionManager getNetworkSessionManager() { return networkSessionManager; }
    public dev.xunknown.crafterslogin.network.ProxyMessagingManager getProxyMessagingManager() { return proxyMessagingManager; }
    public dev.xunknown.crafterslogin.integration.CloudflareWorkerBridge getWorkerBridge() { return workerBridge; }

    // Phase 1 Services Getters
    public dev.xunknown.crafterslogin.services.DiscordWebhookService getDiscordService() { return discordService; }
    public dev.xunknown.crafterslogin.services.HIBPService getHibpService() { return hibpService; }

    // Phase 2 Services Getters
    public dev.xunknown.crafterslogin.services.IPSecurityService getIpSecurityService() { return ipSecurityService; }
    public dev.xunknown.crafterslogin.services.TwoFactorService getTwoFactorService() {
        return twoFactorService;
    }

    public dev.xunknown.crafterslogin.managers.AFKManager getAfkManager() {
        return afkManager;
    }

    public dev.xunknown.crafterslogin.managers.BruteForceManager getBruteForceManager() {
        return bruteForceManager;
    }

    public dev.xunknown.crafterslogin.managers.CaptchaManager getCaptchaManager() {
        return captchaManager;
    }

    public void setAuthenticated(UUID uuid, boolean authenticated) { authenticatedPlayers.put(uuid, authenticated); }
    public void removeAuthenticated(UUID uuid) { authenticatedPlayers.remove(uuid); }
    public boolean isAuthenticated(UUID uuid) { return authenticatedPlayers.getOrDefault(uuid, false); }

    public void setPending2FA(UUID uuid, boolean pending) {
        if (pending) pending2FA.add(uuid);
        else pending2FA.remove(uuid);
    }
    public boolean isPending2FA(UUID uuid) { return pending2FA.contains(uuid); }

    public boolean isPlayerAuthenticated(Player player) {
        if (player.hasPermission("crafterslogin.bypass")) return true;
        return isAuthenticated(player.getUniqueId());
    }
    public void savePlayerOriginalLocation(UUID uuid, org.bukkit.Location location) { playerLocations.put(uuid, location); }
    public org.bukkit.Location getAndRemovePlayerOriginalLocation(UUID uuid) { return playerLocations.remove(uuid); }
    public void markPremiumAuthenticated(UUID uuid) { premiumAuthenticated.put(uuid, true); }
    public boolean isPremiumAuthenticated(UUID uuid) { return premiumAuthenticated.getOrDefault(uuid, false); }
    public void clearPremiumAuthentication(UUID uuid) { premiumAuthenticated.remove(uuid); }

    // --- Premium authentication by name (standalone, no setUniqueId) ---

    /** Marks the player as premium-authenticated by username (used in standalone mode). */
    public void markPremiumAuthenticatedByName(String username) {
        premiumAuthenticatedByName.add(username.toLowerCase());
    }

    /** Returns true if the player was verified by ProtocolLib in this session. */
    public boolean isPremiumAuthenticatedByName(String username) {
        return premiumAuthenticatedByName.contains(username.toLowerCase());
    }

    /** Removes the premium-by-name authentication mark. */
    public void clearPremiumAuthenticationByName(String username) {
        premiumAuthenticatedByName.remove(username.toLowerCase());
    }

}
