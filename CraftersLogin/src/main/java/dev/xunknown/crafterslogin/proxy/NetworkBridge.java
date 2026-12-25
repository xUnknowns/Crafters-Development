package dev.xunknown.crafterslogin.proxy;

import com.google.common.io.ByteArrayDataInput;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * NetworkBridge - Handles plugin messaging channels for proxy communication
 * 
 * This class manages:
 * 1. BungeeCord channel ("BungeeCord") - Legacy support
 * 2. Velocity channel ("velocity:player_info") - Modern Velocity support
 * 3. CraftersLogin channels for authentication
 * 
 * It also implements a heartbeat system to detect direct connection attempts.
 * If a player joins but no proxy message is received within the timeout,
 * the connection is flagged as suspicious.
 */
public class NetworkBridge implements PluginMessageListener {
    
    // Standard BungeeCord plugin channel
    public static final String BUNGEE_CHANNEL = "BungeeCord";
    
    // Velocity modern forwarding channel (player info)
    public static final String VELOCITY_CHANNEL = "velocity:player_info";
    
    // CraftersLogin custom channels
    public static final String AUTH_CHANNEL = "crafterslogin:auth";
    public static final String PREMIUM_CHANNEL = "crafterslogin:premium";
    public static final String VERIFY_CHANNEL = "crafterslogin:verify"; // For proxy verification ping/pong
    
    private final CraftersLogin plugin;
    private final ProxyValidator proxyValidator;
    
    // Track pending proxy confirmations (player UUID -> timestamp)
    private final Map<UUID, Long> pendingProxyConfirmations;
    
    // Track confirmed proxy connections
    private final Map<UUID, Boolean> confirmedProxyConnections;
    
    // Track pending proxy plugin verifications (UUID -> join timestamp)
    // Used to verify the proxy has CraftersLogin installed
    private final Map<UUID, Long> pendingProxyVerifications;
    
    // Track verified proxy plugin installations (UUID -> verified)
    private final Map<UUID, Boolean> verifiedProxyPlugin;
    
    // Heartbeat timeout in milliseconds
    private long heartbeatTimeout;
    
    // Proxy verification timeout (how long to wait for pong response)
    private long verificationTimeout;
    
    // Whether to kick players without proxy heartbeat
    private boolean strictMode;
    
    private boolean initialized = false;
    private int heartbeatTaskId = -1;
    
    public NetworkBridge(CraftersLogin plugin, ProxyValidator proxyValidator) {
        this.plugin = plugin;
        this.proxyValidator = proxyValidator;
        this.pendingProxyConfirmations = new ConcurrentHashMap<>();
        this.confirmedProxyConnections = new ConcurrentHashMap<>();
        this.pendingProxyVerifications = new ConcurrentHashMap<>();
        this.verifiedProxyPlugin = new ConcurrentHashMap<>();
    }
    
    /**
     * Initialize and register plugin channels
     */
    public void initialize() {
        if (initialized) {
            return;
        }
        
        // Load configuration
        this.heartbeatTimeout = plugin.getConfig().getLong("proxy.heartbeat-timeout", 5000); // 5 seconds default
        this.verificationTimeout = plugin.getConfig().getLong("proxy.verification-timeout", 3000); // 3 seconds default
        this.strictMode = plugin.getConfig().getBoolean("proxy.strict-mode", false);
        
        // Register incoming channels
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, BUNGEE_CHANNEL, this);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, VELOCITY_CHANNEL, this);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, PREMIUM_CHANNEL, this);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, VERIFY_CHANNEL, this);
        
        // Register outgoing channels
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, BUNGEE_CHANNEL);
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, VELOCITY_CHANNEL);
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, PREMIUM_CHANNEL);
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, VERIFY_CHANNEL);
        
        // Start heartbeat check task
        startHeartbeatTask();
        
        initialized = true;
        plugin.getLogger().info("[NetworkBridge] Plugin messaging channels registered:");
        plugin.getLogger().info("[NetworkBridge] Incoming channels: " + BUNGEE_CHANNEL + ", " + VELOCITY_CHANNEL + ", " + PREMIUM_CHANNEL + ", " + VERIFY_CHANNEL);
        plugin.getLogger().info("[NetworkBridge] Outgoing channels: " + BUNGEE_CHANNEL + ", " + VELOCITY_CHANNEL + ", " + PREMIUM_CHANNEL + ", " + VERIFY_CHANNEL);
        plugin.getLogger().info("[NetworkBridge] CRITICAL VERIFY_CHANNEL value: '" + VERIFY_CHANNEL + "'");
    }
    
    /**
     * Shutdown and cleanup
     */
    public void shutdown() {
        if (!initialized) {
            return;
        }
        
        // Stop heartbeat task
        if (heartbeatTaskId != -1) {
            Bukkit.getScheduler().cancelTask(heartbeatTaskId);
        }
        
        // Unregister channels
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, BUNGEE_CHANNEL, this);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, VELOCITY_CHANNEL, this);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, PREMIUM_CHANNEL, this);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, VERIFY_CHANNEL, this);
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, BUNGEE_CHANNEL);
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, VELOCITY_CHANNEL);
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, PREMIUM_CHANNEL);
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, VERIFY_CHANNEL);
        
        pendingProxyConfirmations.clear();
        confirmedProxyConnections.clear();
        pendingProxyVerifications.clear();
        verifiedProxyPlugin.clear();
        
        initialized = false;
        plugin.getLogger().info("[NetworkBridge] Plugin messaging channels unregistered");
    }
    
    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        // DEBUG: Log ALL messages first (no filters) to detect transport issues
        plugin.getLogger().info("¡LLEGÓ UN MENSAJE! Channel: " + channel + " | Player: " + player.getName() + " | Size: " + message.length + " bytes");
        
        try {
            if (channel.equals(BUNGEE_CHANNEL)) {
                handleBungeeMessage(player, message);
            } else if (channel.equals(VELOCITY_CHANNEL)) {
                handleVelocityMessage(player, message);
            } else if (channel.equals(PREMIUM_CHANNEL)) {
                handlePremiumMessage(player, message);
            } else if (channel.equals(VERIFY_CHANNEL)) {
                plugin.getLogger().info("[NetworkBridge] Processing VERIFY_CHANNEL message from " + player.getName());
                handleVerifyMessage(player, message);
            } else {
                plugin.getLogger().info("[NetworkBridge] Message from unknown channel: " + channel);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "[NetworkBridge] Error processing message from " + channel, e);
        }
    }
    
    /**
     * Handle BungeeCord plugin messages
     */
    private void handleBungeeMessage(Player player, byte[] message) {
        if (message == null) return;
        ByteArrayDataInput in = ByteStreams.newDataInput(message);
        String subchannel = in.readUTF();
        
        // Mark proxy as detected
        markProxyDetected(player.getUniqueId(), "BungeeCord");
        
        // Handle specific subchannels
        if ("ForwardToPlayer".equals(subchannel) || "Forward".equals(subchannel)) {
            plugin.getLogger().fine("[NetworkBridge] Received BungeeCord forward from " + player.getName());
        }
    }
    
    /**
     * Handle Velocity plugin messages
     */
    private void handleVelocityMessage(Player player, byte[] message) {
        // Velocity player info - marks proxy as detected
        markProxyDetected(player.getUniqueId(), "Velocity");
        
        plugin.getLogger().fine("[NetworkBridge] Received Velocity player info from " + player.getName());
    }
    
    /**
     * Handle CraftersLogin premium channel messages
     */
    private void handlePremiumMessage(Player player, byte[] message) {
        if (message == null) return;
        ByteArrayDataInput in = ByteStreams.newDataInput(message);
        
        try {
            String subchannel = in.readUTF();
            
            if ("premium-auth".equals(subchannel)) {
                String uuidString = in.readUTF();
                UUID uuid = UUID.fromString(uuidString);
                
                // Mark this player as premium authenticated
                plugin.markPremiumAuthenticated(uuid);
                markProxyDetected(player.getUniqueId(), "CraftersLogin");
                
                plugin.getLogger().info("[NetworkBridge] Premium auth received for " + uuid);
            } else if ("proxy-detected".equals(subchannel)) {
                // Explicit proxy detection message
                markProxyDetected(player.getUniqueId(), "CraftersLogin");
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[NetworkBridge] Error parsing premium message: " + e.getMessage());
        }
    }
    
    /**
     * Handle CraftersLogin verify channel messages from proxy
     * nLogin-style: Proxy sends 'proxy-present' when player connects to backend
     */
    private void handleVerifyMessage(Player player, byte[] message) {
        if (message == null) return;
        ByteArrayDataInput in = ByteStreams.newDataInput(message);
        
        try {
            String subchannel = in.readUTF();
            
            if ("proxy-present".equals(subchannel)) {
                // nLogin-style: Proxy initiated handshake
                String uuidString = in.readUTF();
                String playerName = in.readUTF();
                UUID uuid = UUID.fromString(uuidString);
                
                // Mark this player's proxy as verified (has CraftersLogin installed)
                pendingProxyVerifications.remove(uuid);
                verifiedProxyPlugin.put(uuid, true);
                
                plugin.getLogger().info("[NetworkBridge] Proxy plugin VERIFIED for " + playerName + 
                                      " (UUID: " + uuid + ") - CraftersLogin is installed on proxy");
            } else if ("pong".equals(subchannel)) {
                // Legacy: Response to our ping (backward compatibility)
                UUID uuid = player.getUniqueId();
                
                pendingProxyVerifications.remove(uuid);
                verifiedProxyPlugin.put(uuid, true);
                
                plugin.getLogger().info("[NetworkBridge] Proxy plugin verified (legacy pong) for " + player.getName());
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[NetworkBridge] Error parsing verify message: " + e.getMessage());
        }
    }
    
    /**
     * Send a verification ping to the proxy to check if CraftersLogin is installed
     * Call this when a player joins and proxy mode is configured
     */
    public void sendProxyVerificationPing(Player player) {
        if (!initialized) {
            return;
        }
        
        UUID uuid = player.getUniqueId();
        
        // Register as pending verification
        pendingProxyVerifications.put(uuid, System.currentTimeMillis());
        
        // Send ping to proxy
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF("ping");
        out.writeUTF(uuid.toString());
        out.writeUTF(player.getName());
        
        player.sendPluginMessage(plugin, VERIFY_CHANNEL, out.toByteArray());
        
        plugin.getLogger().info("[NetworkBridge] Sent proxy verification ping for " + player.getName());
    }
    
    /**
     * Check if a player's proxy has been verified (plugin installed)
     */
    public boolean isProxyPluginVerified(UUID uuid) {
        return verifiedProxyPlugin.getOrDefault(uuid, false);
    }

    public boolean hasAnyVerifiedProxy() {
        return !verifiedProxyPlugin.isEmpty() || !confirmedProxyConnections.isEmpty();
    }
    
    /**
     * Check if a player has a pending proxy verification
     */
    public boolean hasPendingVerification(UUID uuid) {
        return pendingProxyVerifications.containsKey(uuid);
    }
    
    /**
     * Get the verification timeout in milliseconds
     */
    public long getVerificationTimeout() {
        return verificationTimeout;
    }
    
    /**
     * Register a player for pending proxy verification (nLogin-style)
     * Call this when player joins - proxy will send 'proxy-present' message
     */
    public void registerPendingVerification(UUID uuid) {
        pendingProxyVerifications.put(uuid, System.currentTimeMillis());
        plugin.getLogger().fine("[NetworkBridge] Registered pending verification for " + uuid);
    }
    
    /**
     * Mark a connection as confirmed proxy connection
     */
    private void markProxyDetected(UUID uuid, String source) {
        pendingProxyConfirmations.remove(uuid);
        confirmedProxyConnections.put(uuid, true);
        
        plugin.getLogger().fine("[NetworkBridge] Proxy connection confirmed for " + uuid + " via " + source);
    }
    
    /**
     * Register a player for proxy heartbeat monitoring
     * Call this when a player joins
     */
    public void registerPlayerJoin(UUID uuid) {
        // Only register if proxy mode requires it
        if (proxyValidator.getProxyMode().requiresProxy() && strictMode) {
            pendingProxyConfirmations.put(uuid, System.currentTimeMillis());
        }
    }
    
    /**
     * Unregister a player from monitoring
     * Call this when a player leaves
     */
    public void unregisterPlayer(UUID uuid) {
        pendingProxyConfirmations.remove(uuid);
        confirmedProxyConnections.remove(uuid);
        pendingProxyVerifications.remove(uuid);
        verifiedProxyPlugin.remove(uuid);
    }
    
    /**
     * Check if a player has confirmed proxy connection
     */
    public boolean hasProxyConfirmation(UUID uuid) {
        return confirmedProxyConnections.getOrDefault(uuid, false);
    }
    
    /**
     * Mark a player's proxy connection as confirmed (for external validators like VelocityForwardingHandler)
     * @param uuid The player's UUID
     */
    public void markProxyConfirmed(UUID uuid) {
        pendingProxyConfirmations.remove(uuid);
        confirmedProxyConnections.put(uuid, true);
        plugin.getLogger().fine("[NetworkBridge] External proxy confirmation for " + uuid);
    }
    
    /**
     * Start the heartbeat check task
     */
    private void startHeartbeatTask() {
        heartbeatTaskId = new BukkitRunnable() {
            @Override
            public void run() {
                checkPendingConfirmations();
            }
        }.runTaskTimer(plugin, 20L, 20L).getTaskId(); // Check every second
    }
    
    /**
     * Check pending confirmations and kick players without proxy heartbeat
     */
    private void checkPendingConfirmations() {
        long now = System.currentTimeMillis();
        
        // Check pending proxy confirmations (legacy heartbeat)
        pendingProxyConfirmations.entrySet().removeIf(entry -> {
            UUID uuid = entry.getKey();
            long joinTime = entry.getValue();
            
            // Check if timeout exceeded
            if (now - joinTime > heartbeatTimeout) {
                Player player = Bukkit.getPlayer(uuid);
                if (player != null && player.isOnline()) {
                    // No proxy confirmation received within timeout
                    if (strictMode) {
                        player.kickPlayer(plugin.getMessageManager().getMessageNoPrefix("proxy.proxy-required"));
                        plugin.getLogger().warning("[NetworkBridge] Kicked " + player.getName() + 
                                                 " - no proxy heartbeat received within " + heartbeatTimeout + "ms");
                    }
                }
                return true; // Remove from pending
            }
            
            return false; // Keep in pending
        });
        
        // Check pending proxy plugin verifications (nLogin-style ping/pong)
        // These are handled by ProxySecurityListener, just clean up expired ones here
        pendingProxyVerifications.entrySet().removeIf(entry -> {
            long pingTime = entry.getValue();
            // Remove entries older than 2x timeout (safety cleanup)
            return now - pingTime > verificationTimeout * 2;
        });
    }
    
    /**
     * Send a message through BungeeCord channel
     */
    public void sendBungeeMessage(Player player, String subchannel, String data) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF(subchannel);
        out.writeUTF(data);
        player.sendPluginMessage(plugin, BUNGEE_CHANNEL, out.toByteArray());
    }
    
    /**
     * Send a message to Velocity proxy
     */
    public void sendVelocityMessage(Player player, String subchannel, String data) {
        ByteArrayDataOutput out = ByteStreams.newDataOutput();
        out.writeUTF(subchannel);
        out.writeUTF(data);
        player.sendPluginMessage(plugin, VELOCITY_CHANNEL, out.toByteArray());
    }
    
    /**
     * Check if network bridge is initialized
     */
    public boolean isInitialized() {
        return initialized;
    }
    
    /**
     * Get the heartbeat timeout in milliseconds
     */
    public long getHeartbeatTimeout() {
        return heartbeatTimeout;
    }
    
    /**
     * Check if strict mode is enabled
     */
    public boolean isStrictMode() {
        return strictMode;
    }
}
