package dev.xunknown.crafterslogin.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import org.slf4j.Logger;
import org.yaml.snakeyaml.Yaml;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Plugin(
    id = "crafterslogin",
    name = "CraftersLogin",
    version = "3.1",
    authors = {"Crafters Development"},
    dependencies = {@Dependency(id = "craftersgate")}
)
public class CraftersLoginVelocity {
    private static final String VERSION = "3.1";

    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private final ChannelIdentifier premiumChannel;
    private final ChannelIdentifier verifyChannel;

    private Map<String, Object> config;
    private Map<String, Object> messages;
    private ProxyRustLoginBridge rustBridge;
    private VelocityDatabase database;
    private MojangAPI mojangAPI;
    private PremiumManager premiumManager;
    private PremiumCacheManager cacheManager;
    private ScheduledTask telemetryTask;
    private final Map<UUID, Boolean> authenticatedPlayers = new HashMap<>();

    @Inject
    public CraftersLoginVelocity(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.premiumChannel = MinecraftChannelIdentifier.create("crafterslogin", "premium");
        this.verifyChannel = MinecraftChannelIdentifier.create("crafterslogin", "verify");
    }

    @Subscribe
    public void onInitialize(ProxyInitializeEvent event) {
        logger.info("CraftersLogin v{} [VELOCITY MODE] - Initializing...", VERSION);

        ClassLoader gateLoader = server.getPluginManager()
                .getPlugin("craftersgate")
                .flatMap(container -> container.getInstance())
                .map(instance -> instance.getClass().getClassLoader())
                .orElse(null);
        if (gateLoader == null) {
            logger.error("[CraftersLogin] CraftersGate is required on Velocity to run CraftersLogin.");
            return;
        }

        rustBridge = ProxyRustLoginBridge.connect(gateLoader, logger::info, logger::error);
        if (rustBridge == null) {
            logger.error("[CraftersLogin] Failed to connect CraftersGate native core on Velocity.");
            return;
        }

        File dir = dataDirectory.toFile();
        if (!dir.exists()) {
            dir.mkdirs();
        }

        loadConfig();
        loadMessages();

        mojangAPI = new MojangAPI();
        cacheManager = new PremiumCacheManager();
        initDatabase();

        if (database != null && database.isConnected()) {
            premiumManager = new PremiumManager(database, mojangAPI, logger);
            logger.info("[Premium] Rust store connected - premium system active");
        } else {
            logger.warn("[Premium] Rust store offline - premium features disabled");
            premiumManager = null;
        }

        rustBridge.reportTelemetryConfig(VERSION, isTelemetryEnabled());
        telemetryTask = server.getScheduler()
                .buildTask(this, () -> rustBridge.reportTelemetryStatus(VERSION, true, isTelemetryEnabled()))
                .repeat(5, TimeUnit.MINUTES)
                .schedule();

        server.getEventManager().register(this, new PremiumLoginListener(premiumManager, cacheManager, mojangAPI, logger, premiumChannel, messages));
        server.getEventManager().register(this, new SpigotMessageListener(server, cacheManager, premiumManager, logger, premiumChannel, verifyChannel));

        server.getChannelRegistrar().register(premiumChannel);
        server.getChannelRegistrar().register(verifyChannel);

        logger.info("CraftersLogin v{} [VELOCITY] enabled successfully!", VERSION);
    }

    @Subscribe
    public void onShutdown(ProxyShutdownEvent event) {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        if (rustBridge != null) {
            rustBridge.reportTelemetryStatus(VERSION, true, false);
        }
    }

    @SuppressWarnings("unchecked")
    private boolean isTelemetryEnabled() {
        if (config != null && config.get("telemetry") instanceof Map<?, ?> map) {
            Object val = ((Map<String, Object>) map).get("enabled");
            if (val != null) return Boolean.parseBoolean(val.toString());
        }
        return true;
    }

    private void initDatabase() {
        database = VelocityDatabaseFactory.createDatabase(rustBridge, config, dataDirectory);
        cacheManager = new PremiumCacheManager();
        String dbType = VelocityDatabaseFactory.isMySQL(config) ? "MySQL (Rust)" : "SQLite (Rust)";
        logger.info("[Premium] Database initialized ({})", dbType);
    }


    private void loadConfig() {
        File configFile = new File(dataDirectory.toFile(), "proxy-config.yml");

        if (!configFile.exists()) {
            // Create default config from resource
            try (InputStream is = getClass().getResourceAsStream("/proxy-config.yml")) {
                if (is != null) {
                    Files.copy(is, configFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    logger.info("Created default proxy-config.yml");
                } else {
                    // Create minimal default config
                    String defaultConfig = """
                        # CraftersLogin Proxy Configuration
                        proxy-config-version: 5

                        # Server configuration
                        auth-server: "auth"
                        lobby-server: "lobby"

                        # Messages
                        kick-messages:
                          not-authenticated: "You must authenticate before joining this server."
                          auth-server-only: "You can only connect to this server through the proxy."
                        """;
                    try (FileWriter writer = new FileWriter(configFile)) {
                        writer.write(defaultConfig);
                    }
                    logger.info("Created default proxy-config.yml");
                }
            } catch (Exception e) {
                logger.error("Failed to create proxy-config.yml", e);
            }
        }

        // Load config
        try (FileReader reader = new FileReader(configFile)) {
            Yaml yaml = new Yaml();
            config = yaml.load(reader);
            if (config == null) {
                config = new HashMap<>();
            }
            logger.info("Loaded proxy-config.yml");
        } catch (Exception e) {
            logger.error("Failed to load proxy-config.yml", e);
            config = new HashMap<>();
        }
    }

    private void loadMessages() {
        File messagesFile = new File(dataDirectory.toFile(), "messages-proxy.yml");

        if (!messagesFile.exists()) {
            // Create default messages from resource
            try (InputStream is = getClass().getResourceAsStream("/messages-proxy.yml")) {
                if (is != null) {
                    Files.copy(is, messagesFile.toPath(), StandardCopyOption.REPLACE_EXISTING);
                    logger.info("Created default messages-proxy.yml");
                } else {
                    // Create minimal default messages
                    String defaultMessages = """
                        # =====================================================
                        #   CraftersLogin Proxy - Messages
                        #   Use & for colors. Supports HEX: &#RRGGBB
                        # =====================================================

                        messages-proxy-version: 5

                        proxy:
                          connecting-auth-server: "&eConnecting you to authentication server..."
                          auth-required: "&cYou must authenticate before joining this server."
                          session-restored: "&aYour session has been restored. Welcome back!"
                          redirecting-to-server: "&aRedirecting you to &f{server}&a..."
                        """;
                    try (FileWriter writer = new FileWriter(messagesFile)) {
                        writer.write(defaultMessages);
                    }
                    logger.info("Created default messages-proxy.yml");
                }
            } catch (Exception e) {
                logger.error("Failed to create messages-proxy.yml", e);
            }
        }

        // Load messages
        try (FileReader reader = new FileReader(messagesFile)) {
            Yaml yaml = new Yaml();
            messages = yaml.load(reader);
            if (messages == null) {
                messages = new HashMap<>();
            }
            logger.info("Loaded messages-proxy.yml");
        } catch (Exception e) {
            logger.error("Failed to load messages-proxy.yml", e);
            messages = new HashMap<>();
        }
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        logger.info("Player {} connecting through proxy", player.getUsername());

        // Player is not authenticated yet when first connecting
        authenticatedPlayers.put(player.getUniqueId(), false);
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        Player player = event.getPlayer();
        RegisteredServer server = event.getServer();

        Boolean isAuthenticated = authenticatedPlayers.getOrDefault(player.getUniqueId(), false);

        // Send authentication status to backend server
        sendAuthStatusToBackend(player, server, isAuthenticated);

        // Send proxy verification to backend (nLogin-style handshake)
        // This tells the backend that CraftersLogin is installed on the proxy
        sendProxyVerificationToBackend(player, server);

        logger.info("Player {} connected to server {}, authenticated: {}",
            player.getUsername(), server.getServerInfo().getName(), isAuthenticated);
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        Player player = event.getPlayer();
        authenticatedPlayers.remove(player.getUniqueId());
        logger.info("Player {} disconnected from proxy", player.getUsername());
    }

    /**
     * Mark a player as authenticated (called from backend servers via plugin messaging)
     */
    public void setPlayerAuthenticated(UUID uuid) {
        authenticatedPlayers.put(uuid, true);
        logger.info("Player {} marked as authenticated", uuid);
    }

    /**
     * Check if a player is authenticated
     */
    public boolean isPlayerAuthenticated(UUID uuid) {
        return authenticatedPlayers.getOrDefault(uuid, false);
    }

    /**
     * Send authentication status to backend server via plugin messaging
     */
    private void sendAuthStatusToBackend(Player player, RegisteredServer server, boolean isAuthenticated) {
        try {
            // Get the current connection to send message
            Optional<ServerConnection> connectionOpt = player.getCurrentServer();
            if (connectionOpt.isPresent()) {
                ServerConnection connection = connectionOpt.get();

                // Send plugin message to backend
                // Format: "AUTH_STATUS:<player_uuid>:<authenticated>"
                String message = "AUTH_STATUS:" + player.getUniqueId().toString() + ":" + isAuthenticated;
                connection.sendPluginMessage(premiumChannel, message.getBytes());
            }
        } catch (Exception e) {
            logger.error("Failed to send auth status to backend", e);
        }
    }

    /**
     * Send proxy verification to backend server (nLogin-style handshake)
     * This tells the backend that CraftersLogin is installed on the proxy
     * Uses 200ms delay to ensure player is fully connected to backend (critical!)
     */
    private void sendProxyVerificationToBackend(Player player, RegisteredServer server) {
        logger.info("[Verify] Preparing to send verification for {} to server {} (scheduling 200ms delay)",
            player.getUsername(), server.getServerInfo().getName());

        // CRITICAL: Delay 200ms to ensure player is fully "atado" al servidor backend
        // Velocity's network channel may not be ready immediately on ServerConnectedEvent
        this.server.getScheduler().buildTask(this, () -> {
            try {
                // Log before any operation that could fail
                logger.info("[Verify] Attempting to get current server for {} (after 200ms delay)", player.getUsername());

                Optional<ServerConnection> connectionOpt = player.getCurrentServer();
                logger.info("[Verify] player.getCurrentServer() isPresent={} for {}",
                    connectionOpt.isPresent(), player.getUsername());

                if (!connectionOpt.isPresent()) {
                    logger.error("[Verify] FAILED: player.getCurrentServer() is EMPTY for {} - cannot send message!",
                        player.getUsername());
                    return;
                }

                ServerConnection connection = connectionOpt.get();
                logger.info("[Verify] Got ServerConnection for {}, connected server: {}",
                    player.getUsername(), connection.getServerInfo().getName());

                // Check if verifyChannel is registered
                logger.info("[Verify] Using channel ID: {}", verifyChannel.getId());

                // Send verification message using ByteArrayDataOutput for proper format
                java.io.ByteArrayOutputStream baos = new java.io.ByteArrayOutputStream();
                java.io.DataOutputStream out = new java.io.DataOutputStream(baos);

                // Format: subchannel "proxy-present", then UUID and player name
                out.writeUTF("proxy-present");
                out.writeUTF(player.getUniqueId().toString());
                out.writeUTF(player.getUsername());

                byte[] data = baos.toByteArray();
                logger.info("[Verify] Message prepared: {} bytes, sending now...", data.length);

                connection.sendPluginMessage(verifyChannel, data);
                logger.info("[Verify] SUCCESS: Sent proxy verification to backend for {} via channel {}",
                    player.getUsername(), verifyChannel.getId());

            } catch (Exception e) {
                logger.error("[Verify] FAILED: Exception sending proxy verification for " + player.getUsername() + ": " + e.getMessage(), e);
            }
        }).delay(200, java.util.concurrent.TimeUnit.MILLISECONDS).schedule();
    }

    public ProxyServer getServer() {
        return server;
    }

    public Logger getLogger() {
        return logger;
    }
}
