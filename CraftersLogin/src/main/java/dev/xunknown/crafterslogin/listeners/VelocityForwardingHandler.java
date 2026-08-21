package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.proxy.NetworkBridge;
import dev.xunknown.crafterslogin.proxy.ProxyValidator;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitRunnable;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Velocity Modern Forwarding Handler
 *
 * Handles the "velocity:player-info" plugin messaging channel for secure
 * proxy validation using HMAC-SHA256 signatures.
 *
 * Velocity's modern forwarding sends player data (real IP, UUID, skin) through
 * this channel signed with the secret from velocity.toml.
 */
public class VelocityForwardingHandler implements PluginMessageListener, Listener {

    private static final String VELOCITY_CHANNEL = "velocity:player-info";
    private static final int VELOCITY_VERSION = 1;
    private static final int VALIDATION_TIMEOUT_TICKS = 40; // 2 seconds

    private final CraftersLogin plugin;
    private final Map<UUID, PendingVelocityConnection> pendingConnections;
    private byte[] velocitySecret;
    private boolean blockDirectConnections;
    private boolean velocityModeEnabled;

    public VelocityForwardingHandler(CraftersLogin plugin) {
        this.plugin = plugin;
        this.pendingConnections = new ConcurrentHashMap<>();

        // Configuration will be loaded from ProxyValidator in initialize()
        this.velocityModeEnabled = false;
        this.blockDirectConnections = false;
        this.velocitySecret = new byte[0];
    }

    /**
     * Initialize the handler with configuration from ProxyValidator
     * This must be called AFTER ProxyValidator.initialize()
     */
    public void initialize() {
        ProxyValidator validator = plugin.getProxyValidator();
        if (validator == null || !validator.isInitialized()) {
            plugin.getLogger().warning("[Velocity] ProxyValidator not initialized - cannot determine proxy mode");
            return;
        }

        this.velocityModeEnabled = validator.getProxyMode().acceptsVelocity();
        this.blockDirectConnections = false; // Direct connection blocking removed

        // Get secret from ProxyValidator (which reads from paper-global.yml)
        String secret = validator.getVelocitySecret();
        this.velocitySecret = secret.getBytes(StandardCharsets.UTF_8);

        // Validate secret
            if (velocityModeEnabled) {
                if (secret.isEmpty()) {
                    // Informational only: velocity secret absent. Do not spam warnings.
                    plugin.getLogger().info("[Velocity] No velocity secret configured in paper-global.yml (proxy secret not set)");
                } else if (secret.length() < 16) {
                    plugin.getLogger().info("[Velocity] velocity secret is shorter than 16 characters; consider a longer secret for better security");
                }
            }
    }

    /**
     * Register the velocity:player-info channel
     */
    public void register() {
        if (!velocityModeEnabled) {
            plugin.getLogger().info("[Velocity] Modern forwarding is disabled (proxy-mode is not VELOCITY)");
            return;
        }

        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, VELOCITY_CHANNEL, this);
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("[Velocity] Modern forwarding handler registered on channel: " + VELOCITY_CHANNEL);
    }

    /**
     * Unregister channels and clean up
     */
    public void unregister() {
        if (velocityModeEnabled) {
            plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, VELOCITY_CHANNEL, this);
        }
        pendingConnections.clear();
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!channel.equals(VELOCITY_CHANNEL)) {
            return;
        }

        plugin.getLogger().info("[Velocity] Received " + channel + " message for " + player.getName() +
            " (length: " + message.length + " bytes, velocityModeEnabled: " + velocityModeEnabled + ")");

        if (!velocityModeEnabled) {
            plugin.getLogger().warning("[Velocity] Received message but Velocity mode is disabled!");
            return;
        }

        UUID playerUuid = player.getUniqueId();

        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(message));

            // Read the MAC address
            byte[] receivedMac = new byte[32]; // HMAC-SHA256 is 32 bytes
            in.readFully(receivedMac);

            // Read the rest of the message (the actual data)
            byte[] remainingData = new byte[in.available()];
            in.readFully(remainingData);

            // Validate the signature
            if (!validateSignature(receivedMac, remainingData)) {
                plugin.getLogger().warning("[Velocity] Invalid HMAC signature from player: " + player.getName() + " (possible forgery attempt)");
                handleInvalidToken(player);
                return;
            }

            // Parse the forwarded data
            DataInputStream dataStream = new DataInputStream(new ByteArrayInputStream(remainingData));

            int version = readVarInt(dataStream);
            if (version != VELOCITY_VERSION) {
                plugin.getLogger().warning("[Velocity] Unsupported forwarding version: " + version);
                return;
            }

            // Read forwarded player info
            String forwardedAddress = readString(dataStream);
            InetAddress realAddress = InetAddress.getByName(forwardedAddress);
            UUID forwardedUuid = readUUID(dataStream);
            readString(dataStream); // username - read from stream but not needed (player.getName() is used)

            // Read skin properties (if any)
            int propertiesCount = readVarInt(dataStream);
            for (int i = 0; i < propertiesCount; i++) {
                readString(dataStream); // propertyName - read and discard
                readString(dataStream); // propertyValue - read and discard
                readString(dataStream); // propertySignature - read and discard
                // Paper handles skin validation; we only need to advance the stream
            }

            // Validate UUID matches
            if (!forwardedUuid.equals(playerUuid)) {
                plugin.getLogger().warning("[Velocity] UUID mismatch for player " + player.getName() +
                    ": expected " + playerUuid + ", got " + forwardedUuid);
                handleInvalidToken(player);
                return;
            }

            // Mark connection as validated
            PendingVelocityConnection connection = pendingConnections.get(playerUuid);
            if (connection != null) {
                connection.markValidated(realAddress, forwardedUuid);
                plugin.getLogger().info("[Velocity] Validated connection for " + player.getName() +
                    " from " + realAddress.getHostAddress());

                // Connection validated successfully - real IP and UUID extracted
            }

            // IMPORTANT: Notify NetworkBridge that this is a valid proxy connection
            // This prevents ProxySecurityListener from blocking the player
            NetworkBridge networkBridge = plugin.getNetworkBridge();
            if (networkBridge != null) {
                networkBridge.markProxyConfirmed(playerUuid);
                plugin.getLogger().fine("[Velocity] Proxy confirmation sent to NetworkBridge for " + player.getName());
            }

        } catch (Exception e) {
            plugin.getLogger().warning("[Velocity] Error processing forwarding message for " + player.getName() + ": " + e.getMessage());
            handleInvalidToken(player);
        }
    }

    /**
     * Player is attempting to login - start tracking
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerLogin(PlayerLoginEvent event) {
        if (!velocityModeEnabled || !blockDirectConnections) {
            return;
        }

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // Check if already validated by Velocity message
        NetworkBridge networkBridge = plugin.getNetworkBridge();
        if (networkBridge != null && networkBridge.hasProxyConfirmation(uuid)) {
            plugin.getLogger().fine("[Velocity] Player " + player.getName() + " already validated, allowing login");
            return; // Already validated, don't block
        }

        // Track pending connection
        PendingVelocityConnection pending = new PendingVelocityConnection(player);
        pendingConnections.put(uuid, pending);

        // Schedule validation timeout check
        new BukkitRunnable() {
            @Override
            public void run() {
                checkValidationTimeout(player);
            }
        }.runTaskLater(plugin, VALIDATION_TIMEOUT_TICKS);
    }

    /**
     * Player joined - final validation check
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (!velocityModeEnabled || !blockDirectConnections) {
            return;
        }

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        PendingVelocityConnection pending = pendingConnections.get(uuid);
        if (pending == null || !pending.isValidated()) {
            // No valid velocity message received - direct connection
            String kickMessage = plugin.getMessageManager().getMessage("velocity.proxy-required",
                "&cYou must connect through the proxy server.\n&7Direct connections are not allowed.");

            player.kickPlayer(kickMessage);
            plugin.getLogger().warning("[Velocity] Kicked " + player.getName() + " for direct connection attempt (no valid proxy data)");
        }
    }

    /**
     * Clean up on player quit
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        pendingConnections.remove(event.getPlayer().getUniqueId());
    }

    /**
     * Check if validation occurred within timeout
     */
    private void checkValidationTimeout(Player player) {
        if (!player.isOnline()) {
            return;
        }

        UUID uuid = player.getUniqueId();
        PendingVelocityConnection pending = pendingConnections.get(uuid);

        if (pending == null || !pending.isValidated()) {
            // Still not validated after timeout - kick
            String kickMessage = plugin.getMessageManager().getMessage("velocity.proxy-required",
                "&cYou must connect through the proxy server.\n&7Direct connections are not allowed.");

            // Use synchronous kick for safety
            plugin.getServer().getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    player.kickPlayer(kickMessage);
                    plugin.getLogger().warning("[Velocity] Kicked " + player.getName() +
                        " - validation timeout (no velocity data received)");
                }
            });
        }
    }

    /**
     * Handle invalid token - kick player
     */
    private void handleInvalidToken(Player player) {
        String kickMessage = plugin.getMessageManager().getMessage("velocity.invalid-token");

        player.kickPlayer(kickMessage);
        plugin.getLogger().warning("[Velocity] Kicked " + player.getName() + " for invalid forwarding token");
    }

    /**
     * Validate HMAC-SHA256 signature
     */
    private boolean validateSignature(byte[] receivedMac, byte[] data) {
        if (velocitySecret.length == 0) {
            return false;
        }

        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            SecretKeySpec secretKey = new SecretKeySpec(velocitySecret, "HmacSHA256");
            mac.init(secretKey);
            byte[] computedMac = mac.doFinal(data);
            return MessageDigest.isEqual(receivedMac, computedMac);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            plugin.getLogger().severe("[Velocity] Error validating signature: " + e.getMessage());
            return false;
        }
    }

    // Helper methods for reading Velocity's protocol data

    private int readVarInt(DataInputStream in) throws Exception {
        int result = 0;
        int shift = 0;
        while (true) {
            byte b = in.readByte();
            result |= (b & 0x7F) << shift;
            if ((b & 0x80) == 0) {
                return result;
            }
            shift += 7;
            if (shift >= 32) {
                throw new RuntimeException("VarInt too big");
            }
        }
    }

    private String readString(DataInputStream in) throws Exception {
        int length = readVarInt(in);
        byte[] bytes = new byte[length];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private UUID readUUID(DataInputStream in) throws Exception {
        long mostSig = in.readLong();
        long leastSig = in.readLong();
        return new UUID(mostSig, leastSig);
    }

    /**
     * Check if Paper's velocity support is enabled in paper-global.yml
     * This should be called from the main plugin's onEnable()
     */
    public static void checkPaperVelocitySupport(CraftersLogin plugin) {
        try {
            // Check if we're on Paper
            if (!plugin.getServer().getVersion().contains("Paper") &&
                !plugin.getServer().getVersion().contains("Purpur")) {
                plugin.getLogger().warning("[Velocity] WARNING: This plugin requires Paper/Purpur for Velocity modern forwarding.");
                plugin.getLogger().warning("[Velocity] Spigot/CraftBukkit do not support Velocity's modern forwarding.");
                return;
            }

            // Check paper-global.yml
            java.io.File paperGlobal = new java.io.File("config/paper-global.yml");
            if (!paperGlobal.exists()) {
                paperGlobal = new java.io.File("paper-global.yml");
            }

            if (!paperGlobal.exists()) {
                plugin.getLogger().fine("[Velocity] Cannot find paper-global.yml to verify velocity support");
                return;
            }

            String content = new String(java.nio.file.Files.readAllBytes(paperGlobal.toPath()));

            // Simple check for velocity enabled setting
            boolean velocityEnabled = content.contains("enabled: true") &&
                                     (content.contains("velocity:") || content.contains("proxies:"));

            if (!velocityEnabled) {
                plugin.getLogger().severe("╔════════════════════════════════════════════════════════════════╗");
                plugin.getLogger().severe("║               VELOCITY SUPPORT NOT ENABLED!                    ║");
                plugin.getLogger().severe("║                                                                ║");
                plugin.getLogger().severe("║  Paper's velocity support is disabled or not configured.       ║");
                plugin.getLogger().info("[Velocity] Velocity support information");
                plugin.getLogger().severe("║                                                                ║");
                plugin.getLogger().severe("║  proxies:                                                      ║");
                plugin.getLogger().severe("║    velocity:                                                   ║");
                plugin.getLogger().severe("║      enabled: true                                             ║");
                plugin.getLogger().severe("║      online-mode: true                                         ║");
                plugin.getLogger().severe("║      secret: 'YOUR_SECRET_HERE'                                ║");
                plugin.getLogger().severe("║                                                                ║");
                plugin.getLogger().severe("║  The secret must match velocity.toml forwarding-secret         ║");
                plugin.getLogger().severe("╚════════════════════════════════════════════════════════════════╝");
            } else {
                plugin.getLogger().info("[Velocity] Paper velocity support appears to be enabled.");
            }

        } catch (Exception e) {
            plugin.getLogger().warning("[Velocity] Could not verify Paper velocity support: " + e.getMessage());
        }
    }

    /**
     * Data class to track pending velocity connections
     */
    private static class PendingVelocityConnection {
        private volatile boolean validated = false;

        PendingVelocityConnection(Player player) {
            // player and connectTime are only needed for construction context;
            // validation state is tracked via the validated flag below.
        }

        void markValidated(InetAddress realAddress, UUID forwardedUuid) {
            this.validated = true;
        }

        boolean isValidated() {
            return validated;
        }

    }
}
