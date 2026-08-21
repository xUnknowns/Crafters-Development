package dev.xunknown.crafterslogin.proxy;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;

import java.net.InetAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * ProxySecurityListener - Enforces proxy validation using Paper API and NetworkBridge
 * 
 * This listener uses:
 * 1. AsyncPlayerPreLoginEvent - earliest point to check connections
 * 2. PlayerLoginEvent - validates proxy confirmation from NetworkBridge
 * 3. NetworkBridge - tracks proxy confirmations via plugin messaging
 * 
 * ProtocolLib is NOT required - all detection is done through standard Paper API.
 */
public class ProxySecurityListener implements Listener {
    
    private final CraftersLogin plugin;
    private final ProxyValidator proxyValidator;
    private final NetworkBridge networkBridge;
    
    // Track connection attempts for validation timing
    private final Map<UUID, ConnectionAttempt> connectionAttempts;
    
    public ProxySecurityListener(CraftersLogin plugin, ProxyValidator proxyValidator, 
                                  NetworkBridge networkBridge) {
        this.plugin = plugin;
        this.proxyValidator = proxyValidator;
        this.networkBridge = networkBridge;
        this.connectionAttempts = new ConcurrentHashMap<>();
    }
    
    /**
     * Register this listener
     */
    public void register() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        plugin.getLogger().info("[Proxy] Security listener registered (ProtocolLib-free)");
    }
    
    /**
     * Unregister this listener (cleanup)
     */
    public void unregister() {
        connectionAttempts.clear();
    }
    
    /**
     * Handle pre-login event - earliest async point to track connections
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        ProxyMode mode = proxyValidator.getProxyMode();
        
        // Only track and check when in STANDALONE mode (no proxy configured)
        // When proxy is configured, let the proxy handle everything
        if (mode != ProxyMode.NONE) {
            return;
        }
        
        UUID uuid = event.getUniqueId();
        String name = event.getName();
        InetAddress address = event.getAddress();
        
        // Record connection attempt for tracking
        connectionAttempts.put(uuid, new ConnectionAttempt(uuid, name, address, System.currentTimeMillis()));
        plugin.getLogger().info("[Proxy] Jugador " + name + " desde " + address.getHostAddress() +
                                 " intentó conectar a servidor STANDALONE (proxy no configurado)");

        // No Mojang pre-login verification in standalone mode. Recording attempt only.
    }
    
    /**
     * Handle login event - validate proxy configuration
     * 
     * ONLY blocks when server is in STANDALONE mode (no proxy configured).
     * When proxy is configured (Velocity/BungeeCord), connections are allowed.
     * 
     * Logic:
     * - Standalone (no proxy): Block with message asking to configure proxy
     * - Velocity/BungeeCord: Allow (proxy handles authentication)
     */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerLogin(PlayerLoginEvent event) {
        ProxyMode mode = proxyValidator.getProxyMode();
        
        // Only block when in STANDALONE mode (no proxy configured)
        // If proxy is configured, allow connections through
        if (mode != ProxyMode.NONE) {
            // Proxy is configured - allow Paper/proxy to handle validation natively
            return;
        }
        
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        
        try {
            ConnectionAttempt attempt = connectionAttempts.get(uuid);
            String ip = attempt != null ? attempt.getAddress().getHostAddress() : "unknown";
            
            // Server is standalone - block with configurable message to configure proxy
            String kickMessage = proxyValidator.getDirectConnectionKickMessage();
            event.disallow(PlayerLoginEvent.Result.KICK_OTHER, kickMessage);
            
            plugin.getLogger().warning("[Proxy] BLOCKED " + name + " from " + ip + " - STANDALONE MODE (no proxy configured)");
            plugin.getLogger().warning("[Proxy] Detected mode: " + mode + " | Source: " + proxyValidator.getDetectedSource());
            plugin.getLogger().fine("[Proxy] To enable proxy: Configure Velocity in paper-global.yml");
            
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "[Proxy] Error durante validación de login para " + name, e);
        }
    }
    
    /**
     * Handle player join - wait for proxy verification (nLogin-style)
     * 
     * Two-tier verification:
     * 1. STANDALONE mode: Already blocked in PlayerLoginEvent
     * 2. VELOCITY/BUNGEE mode: Wait for proxy to send 'proxy-present' message
     * 
     * nLogin-style architecture:
     * - Proxy sends 'proxy-present' message to backend when player connects (ServerConnectedEvent)
     * - Backend waits and checks if message received within timeout
     * - If no message received, proxy plugin is not installed -> kick player
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        String name = player.getName();
        ProxyMode mode = proxyValidator.getProxyMode();
        
        // Clean up connection attempt tracking
        connectionAttempts.remove(uuid);
        
        // If proxy is configured, wait for proxy plugin to announce itself (nLogin-style)
        if (mode.requiresProxy()) {
            plugin.getLogger().info("[Proxy] Proxy mode " + mode + " detected (from " + proxyValidator.getDetectedSource() + ") - waiting for proxy plugin verification...");
            plugin.getLogger().info("[Proxy] Player " + name + " joined. Waiting for proxy 'proxy-present' message...");
            
            // Register player as pending verification (proxy will send message)
            networkBridge.registerPendingVerification(uuid);
            
            // Schedule verification check after timeout
            long timeoutTicks = networkBridge.getVerificationTimeout() / 50; // Convert ms to ticks (20 ticks/sec)
            if (timeoutTicks < 1) timeoutTicks = 60; // Default 3 seconds
            
            plugin.getLogger().info("[Proxy] Waiting " + (timeoutTicks * 50) + "ms for proxy plugin announcement...");
            
            final String playerName = name;
            new BukkitRunnable() {
                @Override
                public void run() {
                    if (!player.isOnline()) {
                        plugin.getLogger().info("[Proxy] Player " + playerName + " disconnected before verification");
                        return; // Player already left
                    }
                    
                    // Check if proxy plugin sent verification message
                    boolean verified = networkBridge.isProxyPluginVerified(uuid);
                    plugin.getLogger().info("[Proxy] Verification result for " + playerName + ": " + (verified ? "VERIFIED" : "NOT VERIFIED"));
                    
                    if (!verified) {
                        // No message from proxy plugin - kick player with configurable message
                        player.kickPlayer(proxyValidator.getPluginMissingKickMessage());
                        plugin.getLogger().warning("[Proxy] KICKED " + player.getName() + 
                                                 " - CraftersLogin not detected on proxy (timeout - no 'proxy-present' received)");
                    } else {
                        plugin.getLogger().info("[Proxy] VERIFIED " + player.getName() + 
                                              " - CraftersLogin is installed on proxy, all systems active");
                        // Note: Player still needs to /login or /register after proxy verification
                    }
                }
            }.runTaskLater(plugin, timeoutTicks);
        } else {
            plugin.getLogger().info("[Proxy] Player " + name + " joined - no proxy verification needed (standalone mode)");
        }
    }
    
    /**
     * Handle player quit - cleanup
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        
        // Unregister from NetworkBridge
        networkBridge.unregisterPlayer(uuid);
        
        // Clean up connection attempt tracking
        connectionAttempts.remove(uuid);
    }
    
    
    /**
     * Data class to track connection attempts
     */
    private static class ConnectionAttempt {
        private final InetAddress address;
        
        ConnectionAttempt(UUID uuid, String name, InetAddress address, long timestamp) {
            this.address = address;
        }
        
        InetAddress getAddress() {
            return address;
        }
    }
}
