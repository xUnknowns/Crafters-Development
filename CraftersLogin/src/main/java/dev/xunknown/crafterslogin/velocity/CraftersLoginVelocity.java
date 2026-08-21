package dev.xunknown.crafterslogin.velocity;

import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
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

@Plugin(id = "crafterslogin", name = "CraftersLogin", version = "2.1", authors = {"xUnknown"})
public class CraftersLoginVelocity {
    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private final ChannelIdentifier premiumChannel;
    private final ChannelIdentifier verifyChannel;

    private Map<String, Object> config;
    private Map<String, Object> messages;
    private VelocityDatabase database;
    private MojangAPI mojangAPI;
    private PremiumManager premiumManager;
    private PremiumCacheManager cacheManager;
    private Map<UUID, Boolean> authenticatedPlayers = new HashMap<>();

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
        logger.info("CraftersLogin v2.1 [VELOCITY MODE] - Initializing...");

        // Create data directory if not exists
        File dir = dataDirectory.toFile();
        if (!dir.exists()) {
            dir.mkdirs();
        }

        // Load/create proxy-config.yml
        loadConfig();

        // Load/create messages-proxy.yml
        loadMessages();

        // Initialize MySQL database (shared with Spigot)
        initDatabase();

        // Initialize in-memory cache for premium players
        cacheManager = new PremiumCacheManager();

        // Initialize Mojang API with caching
        mojangAPI = new MojangAPI();

        // Initialize Premium Manager (for MySQL shared DB) - only if database connected
        if (database != null && database.isConnected()) {
            premiumManager = new PremiumManager(database, mojangAPI, logger);
            premiumManager.createTable();
            logger.info("[Premium] Database connected - premium system active");
        } else {
            logger.warn("[Premium] No database connection - premium features disabled");
            logger.warn("[Premium] Configure MySQL in config.yml to enable premium auto-login");
            premiumManager = null;
        }

        // Register listeners
        // 1. PremiumLoginListener - handles login logic and forces online-mode
        server.getEventManager().register(this, new PremiumLoginListener(premiumManager, cacheManager, mojangAPI, logger, premiumChannel, messages));

        // 2. SpigotMessageListener - receives enable/disable messages from Spigot and backend verification pings
        server.getEventManager().register(this, new SpigotMessageListener(server, cacheManager, premiumManager, logger, premiumChannel, verifyChannel));

        // Register plugin messaging channels
        server.getChannelRegistrar().register(premiumChannel);
        server.getChannelRegistrar().register(verifyChannel);

        logger.info("CraftersLogin [VELOCITY] enabled successfully!");
        logger.info("[Channel] Registered outgoing channels:");
        logger.info("[Channel]  - premiumChannel: (ID: {})", premiumChannel.getId());
        logger.info("[Channel]  - verifyChannel: (ID: {})", verifyChannel.getId());
        logger.info("[Premium] Auto-login system active. Use /premium in Spigot to enable.");
    }

    private void initDatabase() {
        try {
            // Create database using factory (H2 or MySQL based on config)
            this.database = VelocityDatabaseFactory.createDatabase(config, dataDirectory, logger);

            this.premiumManager = new PremiumManager(database, mojangAPI, logger);
            this.cacheManager = new PremiumCacheManager();

            String dbType = VelocityDatabaseFactory.isMySQL(config) ? "MySQL" : "H2";
            logger.info("[Premium] Database initialized (" + dbType + " mode)");
        } catch (Exception e) {
            logger.error("[Premium] Failed to initialize database: " + e.getMessage());
            logger.warn("[Premium] No database connection - premium features disabled");
            logger.warn("[Premium] Check database configuration in proxy-config.yml");
        }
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
