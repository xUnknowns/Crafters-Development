package dev.xunknown.crafterslogin;

import com.google.inject.Guice;
import com.google.inject.Injector;
import dev.xunknown.crafterslogin.commands.*;
import dev.xunknown.crafterslogin.database.DatabaseFactory;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.encryption.EncryptionBridge;
import dev.xunknown.crafterslogin.gate.LoginGate;
import dev.xunknown.crafterslogin.gate.RustAuthRepository;
import dev.xunknown.crafterslogin.inject.CraftersLoginModule;
import dev.xunknown.crafterslogin.listeners.*;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.managers.SpawnManager;
import dev.xunknown.crafterslogin.proxy.*;
import dev.xunknown.crafterslogin.sentinel.SentinelBridge;
import dev.xunknown.crafterslogin.updater.UpdateChecker;
import dev.xunknown.crafterslogin.utils.BackendPlatform;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * CraftersLogin Backend Module (Paper / Purpur 1.16+) backed by CraftersGate Rust Core.
 */
public class CraftersLogin extends JavaPlugin {
    private static CraftersLogin instance;

    private BackendPlatform backendPlatform;
    private LoginGate loginGate;
    private RustAuthRepository rustAuthRepository;
    private DatabaseManager database;

    private MessageManager messageManager;
    private SessionManager sessionManager;
    private SpawnManager spawnManager;
    private dev.xunknown.crafterslogin.gui.SignLoginManager signLoginManager;
    private dev.xunknown.crafterslogin.services.MailerService mailerService;
    private dev.xunknown.crafterslogin.managers.RecoveryManager recoveryManager;
    private dev.xunknown.crafterslogin.managers.SecurityManager securityManager;
    private dev.xunknown.crafterslogin.managers.StaffSecurityManager staffSecurityManager;

    private ProxyValidator proxyValidator;
    private NetworkBridge networkBridge;
    private ProxySecurityListener proxySecurityListener;
    private VelocityForwardingHandler velocityHandler;
    private volatile boolean standaloneFallbackActive;

    private EncryptionBridge encryptionBridge;
    private UpdateChecker updateChecker;
    private BukkitTask telemetryTask;

    private Injector injector;
    private dev.xunknown.crafterslogin.network.ProxyMessagingManager proxyMessagingManager;
    private dev.xunknown.crafterslogin.network.NetworkSessionManager networkSessionManager;
    private SentinelBridge sentinelBridge;

    // External Services
    private dev.xunknown.crafterslogin.services.DiscordWebhookService discordService;
    private dev.xunknown.crafterslogin.services.HIBPService hibpService;
    private dev.xunknown.crafterslogin.services.IPSecurityService ipSecurityService;
    private dev.xunknown.crafterslogin.services.TwoFactorService twoFactorService;

    // Security Managers
    private dev.xunknown.crafterslogin.managers.AFKManager afkManager;
    private dev.xunknown.crafterslogin.managers.BruteForceManager bruteForceManager;
    private dev.xunknown.crafterslogin.managers.CaptchaManager captchaManager;

    // Integrations
    private dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook synergyHook;
    private final dev.xunknown.crafterslogin.hooks.SynergyStateStore synergyStateStore =
            new dev.xunknown.crafterslogin.hooks.SynergyStateStore();
    private dev.xunknown.crafterslogin.hooks.FloodgateHook floodgateHook;

    private final Map<UUID, Boolean> premiumAuthenticated = new HashMap<>();
    private final Map<UUID, Boolean> authenticatedPlayers = new HashMap<>();
    private final Set<UUID> pending2FA = ConcurrentHashMap.newKeySet();
    private final Map<UUID, org.bukkit.Location> playerLocations = new HashMap<>();
    private final Set<String> premiumAuthenticatedByName = ConcurrentHashMap.newKeySet();

    @Override
    public void onEnable() {
        long startedAt = System.nanoTime();
        instance = this;

        backendPlatform = BackendPlatform.detect();
        if (!backendPlatform.isSupported()) {
            String rule = "+" + "-".repeat(68) + "+";
            getLogger().severe(rule);
            getLogger().severe("| CraftersLogin v" + getDescription().getVersion() + " - UNSUPPORTED PLATFORM");
            getLogger().severe("| Detected : " + backendPlatform.summary());
            getLogger().severe("| Reason   : " + backendPlatform.rejectionReason());
            getLogger().severe(rule);
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        dev.xunknown.crafterslogin.api.CraftersLoginAPI.init(this);

        // 1. Connect CraftersGate Rust core first (required for YAML merge, DB, security, telemetry)
        loginGate = LoginGate.connect(this);
        if (loginGate == null) {
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // 2. Load & non-destructively merge config.yml / messages.yml / sentinel.yml
        saveDefaultConfig();
        loginGate.mergeYaml(new File(getDataFolder(), "config.yml"), "config.yml");
        reloadConfig();

        boolean telemetryEnabled = getConfig().getBoolean("telemetry.enabled", true);
        String version = getDescription().getVersion();
        loginGate.reportTelemetryConfig(version, telemetryEnabled);

        if (!initDatabase()) {
            getLogger().severe("Failed to initialize Rust database store. Disabling CraftersLogin...");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        // 3. Guice & Managers
        injector = Guice.createInjector(new CraftersLoginModule(this, database));

        messageManager = new MessageManager(this);
        loginGate.mergeYaml(new File(getDataFolder(), "messages.yml"), "messages.yml");
        messageManager.loadMessages();

        sessionManager = new SessionManager(this);
        spawnManager = injector.getInstance(SpawnManager.class);
        signLoginManager = new dev.xunknown.crafterslogin.gui.SignLoginManager(this);
        mailerService = new dev.xunknown.crafterslogin.services.MailerService(this);
        recoveryManager = new dev.xunknown.crafterslogin.managers.RecoveryManager(this);
        securityManager = new dev.xunknown.crafterslogin.managers.SecurityManager(this);
        staffSecurityManager = injector.getInstance(dev.xunknown.crafterslogin.managers.StaffSecurityManager.class);

        // 4. Proxy detection & network channels
        initializeProxyDetection();

        networkSessionManager = injector.getInstance(dev.xunknown.crafterslogin.network.NetworkSessionManager.class);
        proxyMessagingManager = injector.getInstance(dev.xunknown.crafterslogin.network.ProxyMessagingManager.class);
        if (proxyValidator.getProxyMode().requiresProxy()) {
            proxyMessagingManager.registerChannels();
            scheduleProxyFallbackCheck();
        }

        // 5. External & Security Services
        discordService = new dev.xunknown.crafterslogin.services.DiscordWebhookService(this);
        hibpService = new dev.xunknown.crafterslogin.services.HIBPService(this);
        ipSecurityService = new dev.xunknown.crafterslogin.services.IPSecurityService(this);
        twoFactorService = new dev.xunknown.crafterslogin.services.TwoFactorService(this);

        afkManager = new dev.xunknown.crafterslogin.managers.AFKManager(this);
        bruteForceManager = new dev.xunknown.crafterslogin.managers.BruteForceManager(this);
        captchaManager = new dev.xunknown.crafterslogin.managers.CaptchaManager(this);

        hookFastLoginIfStandalone();
        initializeSynergy();

        floodgateHook = new dev.xunknown.crafterslogin.hooks.FloodgateHook(this);
        floodgateHook.initialize();

        if (proxyValidator.getProxyMode() == ProxyMode.VELOCITY) {
            velocityHandler = new VelocityForwardingHandler(this);
            velocityHandler.initialize();
            velocityHandler.register();
        }

        registerCommands();
        registerListeners();
        if (synergyHook != null && synergyHook.isAvailable()) {
            Bukkit.getPluginManager().registerEvents(new SynergyRestoreListener(this), this);
        }
        Bukkit.getPluginManager().registerEvents(afkManager, this);
        Bukkit.getPluginManager().registerEvents(captchaManager, this);

        if (proxyValidator.getProxyMode().requiresProxy()) {
            getServer().getMessenger().registerIncomingPluginChannel(this, "crafterslogin:premium",
                    new VelocityMessageListener(this));
            getServer().getMessenger().registerOutgoingPluginChannel(this, "crafterslogin:premium");
        }

        startCleanupTask();
        startTelemetryTask(version);

        // 6. CraftersSentinel Bridge (disabled by default until secret-token is set)
        sentinelBridge = new SentinelBridge(this);
        sentinelBridge.start();

        boolean hasPapi = Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null;
        if (hasPapi) {
            try {
                new dev.xunknown.crafterslogin.placeholders.CraftersLoginPlaceholderExpansion(this).register();
            } catch (Exception e) {
                getLogger().log(Level.WARNING, "Failed to register PlaceholderAPI expansion", e);
            }
        }

        updateChecker = new UpdateChecker(this);
        updateChecker.start();

        long elapsedMs = Math.max(1L, (System.nanoTime() - startedAt) / 1_000_000L);
        printStartupBanner(version, hasPapi, elapsedMs);
    }

    private void hookFastLoginIfStandalone() {
        if (!proxyValidator.getProxyMode().requiresProxy()
                && Bukkit.getPluginManager().isPluginEnabled("FastLogin")) {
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
                                    Player player = (Player) args[0];
                                    Bukkit.getScheduler().runTask(this, () -> {
                                        String ip = player.getAddress() != null && player.getAddress().getAddress() != null
                                                ? player.getAddress().getAddress().getHostAddress()
                                                : "127.0.0.1";
                                        getSessionManager().createSession(player.getUniqueId(), ip);
                                        setAuthenticated(player.getUniqueId(), true);
                                        if (sentinelBridge != null) {
                                            sentinelBridge.emitAuthUpdate(player, true);
                                        }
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
                    getLogger().info("[FastLogin] Hooked standalone premium verification.");
                }
            } catch (Throwable e) {
                getLogger().warning("[FastLogin] Hook skipped: " + e.getMessage());
            }
        }
    }

    private void initializeSynergy() {
        if (Bukkit.getPluginManager().isPluginEnabled("CraftersStaff")) {
            final String secret = "CY-a8F9q2L7xK4mP1wV9zN3bT6vY0cS5dH8jR2eM4kQ7uX1pG9zA3cC5vB8nM2kW7e";
            synergyHook = new dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook(secret);
        }
    }

    private void initializeProxyDetection() {
        proxyValidator = new ProxyValidator(this);
        proxyValidator.initialize();

        networkBridge = new NetworkBridge(this, proxyValidator);
        if (proxyValidator.getProxyMode().requiresProxy()) {
            networkBridge.initialize();
        }
        proxySecurityListener = new ProxySecurityListener(this, proxyValidator, networkBridge);
    }

    private void scheduleProxyFallbackCheck() {
        // After 2 startup intervals without proxy traffic on standalone test setups, switch cleanly to standalone mode.
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!isEnabled() || standaloneFallbackActive || proxyValidator == null) return;
            if (!proxyValidator.getProxyMode().requiresProxy()) return;
            if (Bukkit.getOnlinePlayers().isEmpty() && !networkBridge.hasAnyVerifiedProxy()) {
                activateStandaloneMode();
            }
        }, 60L);
    }

    public void activateStandaloneMode() {
        if (standaloneFallbackActive) return;
        standaloneFallbackActive = true;
        if (proxyValidator != null && proxyValidator.getProxyMode().requiresProxy()) {
            proxyValidator.switchToStandalone();
            getLogger().info("[Network] No proxy responded after startup checks; switched to Standalone mode.");
        }
    }

    @Override
    public void onDisable() {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        if (sentinelBridge != null) {
            sentinelBridge.shutdown();
            sentinelBridge = null;
        }
        if (networkSessionManager != null) {
            networkSessionManager.shutdown();
        }
        if (networkBridge != null) {
            networkBridge.shutdown();
        }
        if (proxySecurityListener != null) {
            proxySecurityListener.unregister();
        }
        if (encryptionBridge != null) {
            try {
                encryptionBridge.disable();
            } catch (Exception ignored) {}
        }
        if (loginGate != null) {
            loginGate.reportTelemetryStatus(getDescription().getVersion(), true, false);
        }
        getLogger().info("CraftersLogin disabled.");
    }

    private boolean initDatabase() {
        try {
            rustAuthRepository = DatabaseFactory.createDatabase(this, loginGate);
            database = rustAuthRepository;
            rustAuthRepository.connect();
            rustAuthRepository.createTables();
            return true;
        } catch (Exception e) {
            getLogger().severe("Failed to initialize Rust database: " + e.getMessage());
            return false;
        }
    }

    private void registerCommands() {
        EmptyTabCompleter emptyTabCompleter = new EmptyTabCompleter();

        bindCommand("crafterslogin", new AdminCommand(this), new CraftersLoginTabCompleter(this));
        bindCommand("serverid", new ServerIdCommand(this), emptyTabCompleter);
        bindCommand("register", new RegisterCommand(this), emptyTabCompleter);
        bindCommand("login", new LoginCommand(this), emptyTabCompleter);
        bindCommand("changepassword", new ChangePasswordCommand(this), emptyTabCompleter);
        bindCommand("unregister", new UnregisterCommand(this), emptyTabCompleter);

        TwoFactorCommand twoFactorCmd = new TwoFactorCommand(this);
        bindCommand("2fa", twoFactorCmd, twoFactorCmd);

        RecoveryCommand recoveryCmd = new RecoveryCommand(this);
        bindCommand("recovery", recoveryCmd, recoveryCmd);

        SecurityAnswerCommand securityAnswerCommand = new SecurityAnswerCommand(this);
        bindCommand("securityanswer", securityAnswerCommand, emptyTabCompleter);
        bindCommand("setsecurityanswer", securityAnswerCommand, emptyTabCompleter);

        bindCommand("premium", new PremiumCommand(this), emptyTabCompleter);
        bindCommand("offline", new OfflineCommand(this), emptyTabCompleter);
    }

    private void bindCommand(String name, org.bukkit.command.CommandExecutor executor,
                             org.bukkit.command.TabCompleter tabCompleter) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) {
            getLogger().warning("[Commands] Command '" + name + "' is missing from plugin.yml");
            return;
        }
        cmd.setExecutor(executor);
        if (tabCompleter != null) {
            cmd.setTabCompleter(tabCompleter);
        }
    }

    private void registerListeners() {
        var pm = getServer().getPluginManager();
        pm.registerEvents(new PlayerJoinListener(this), this);
        pm.registerEvents(new PlayerQuitListener(this), this);
        pm.registerEvents(new PlayerCommandListener(this), this);
        pm.registerEvents(new PlayerMoveListener(this), this);
        pm.registerEvents(new PlayerInteractListener(this), this);
        pm.registerEvents(new PlayerDropListener(this), this);
        pm.registerEvents(new PlayerPickupListener(this), this);
        pm.registerEvents(new InventoryListener(this), this);
        pm.registerEvents(new DiscordEventListener(this, discordService), this);
        pm.registerEvents(new SecurityPreLoginListener(this, ipSecurityService), this);
        pm.registerEvents(new PlayerRespawnListener(this), this);
    }

    private void startCleanupTask() {
        long interval = 20L * 60L * 5L;
        new BukkitRunnable() {
            @Override
            public void run() {
                try {
                    if (sessionManager != null) {
                        sessionManager.cleanupExpiredSessions();
                    }
                    for (UUID uuid : new HashMap<>(authenticatedPlayers).keySet()) {
                        Player player = getServer().getPlayer(uuid);
                        if (player == null || !player.isOnline()) {
                            authenticatedPlayers.remove(uuid);
                            premiumAuthenticated.remove(uuid);
                            playerLocations.remove(uuid);
                        }
                    }
                } catch (Exception e) {
                    getLogger().warning("Error during cleanup task: " + e.getMessage());
                }
            }
        }.runTaskTimer(this, interval, interval);
    }

    private void startTelemetryTask(String version) {
        telemetryTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (loginGate != null) {
                loginGate.reportTelemetryStatus(version, true, getConfig().getBoolean("telemetry.enabled", true));
            }
        }, 20L * 300L, 20L * 300L);
    }

    private void printStartupBanner(String version, boolean hasPapi, long elapsedMs) {
        String rule = "+" + "-".repeat(68) + "+";
        String dbLabel = DatabaseFactory.isMySQL(this) ? "MYSQL (Rust)" : "SQLITE (Rust)";
        String envLabel = proxyValidator.getProxyMode().requiresProxy()
                ? "Proxy (" + proxyValidator.getProxyMode().name() + ")"
                : "Standalone";
        String sentinelLabel = sentinelBridge != null && sentinelBridge.isEnabled()
                ? "Enabled (Server ID: " + (sentinelBridge.getServerId().isEmpty() ? "pending" : sentinelBridge.getServerId()) + ")"
                : "Disabled (sentinel.yml)";

        getLogger().info(rule);
        getLogger().info("| CraftersLogin v" + version + " · RECODING");
        getLogger().info("| Authentication, Security & Real-Time Sentinel Bridge");
        getLogger().info(rule);
        getLogger().info("| Backend     > " + backendPlatform.summary());
        getLogger().info("| Core        > " + loginGate.coreGreeting());
        getLogger().info("| Storage     > " + dbLabel);
        getLogger().info("| Environment > " + envLabel);
        getLogger().info("| Sentinel    > " + sentinelLabel);
        getLogger().info("| Telemetry   > Active -> CraftersGate consolidated pulse");
        getLogger().info("| Hooks       > " + (hasPapi ? "PlaceholderAPI active" : "PlaceholderAPI not installed (optional)"));
        getLogger().info("| Ready       > Enabled in " + elapsedMs + "ms");
        getLogger().info(rule);
    }

    public BackendPlatform getBackendPlatform() { return backendPlatform; }
    public LoginGate getLoginGate() { return loginGate; }
    public RustAuthRepository getRustAuthRepository() { return rustAuthRepository; }
    public SentinelBridge getSentinelBridge() { return sentinelBridge; }
    public ProxyValidator getProxyValidator() { return proxyValidator; }
    public NetworkBridge getNetworkBridge() { return networkBridge; }
    public dev.xunknown.crafterslogin.hooks.FloodgateHook getFloodgateHook() { return floodgateHook; }

    public static CraftersLogin getInstance() { return instance; }
    public DatabaseManager getDatabase() { return database; }
    public MessageManager getMessageManager() { return messageManager; }
    public SessionManager getSessionManager() { return sessionManager; }
    public SpawnManager getSpawnManager() { return spawnManager; }
    public dev.xunknown.crafterslogin.gui.SignLoginManager getSignLoginManager() { return signLoginManager; }
    public dev.xunknown.crafterslogin.services.MailerService getMailerService() { return mailerService; }
    public dev.xunknown.crafterslogin.managers.RecoveryManager getRecoveryManager() { return recoveryManager; }
    public dev.xunknown.crafterslogin.managers.SecurityManager getSecurityManager() { return securityManager; }
    public dev.xunknown.crafterslogin.managers.StaffSecurityManager getStaffSecurityManager() { return staffSecurityManager; }
    public UpdateChecker getUpdateChecker() { return updateChecker; }
    public dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook getSynergyHook() { return synergyHook; }
    public dev.xunknown.crafterslogin.hooks.SynergyStateStore getSynergyStateStore() { return synergyStateStore; }
    public dev.xunknown.crafterslogin.network.NetworkSessionManager getNetworkSessionManager() { return networkSessionManager; }
    public dev.xunknown.crafterslogin.network.ProxyMessagingManager getProxyMessagingManager() { return proxyMessagingManager; }

    public dev.xunknown.crafterslogin.services.DiscordWebhookService getDiscordService() { return discordService; }
    public dev.xunknown.crafterslogin.services.HIBPService getHibpService() { return hibpService; }
    public dev.xunknown.crafterslogin.services.IPSecurityService getIpSecurityService() { return ipSecurityService; }
    public dev.xunknown.crafterslogin.services.TwoFactorService getTwoFactorService() { return twoFactorService; }

    public dev.xunknown.crafterslogin.managers.AFKManager getAfkManager() { return afkManager; }
    public dev.xunknown.crafterslogin.managers.BruteForceManager getBruteForceManager() { return bruteForceManager; }
    public dev.xunknown.crafterslogin.managers.CaptchaManager getCaptchaManager() { return captchaManager; }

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

    public void markPremiumAuthenticatedByName(String username) {
        premiumAuthenticatedByName.add(username.toLowerCase());
    }

    public boolean isPremiumAuthenticatedByName(String username) {
        return premiumAuthenticatedByName.contains(username.toLowerCase());
    }

    public void clearPremiumAuthenticationByName(String username) {
        premiumAuthenticatedByName.remove(username.toLowerCase());
    }
}
