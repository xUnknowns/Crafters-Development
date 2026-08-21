package dev.xunknown.crafterslogin.network;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.xunknown.crafterslogin.CraftersLogin;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * NetworkSessionManager — Manages cross-server network sessions.
 *
 * <p>Storage backend is selected at startup via config:
 * <ul>
 *   <li>{@code network-sessions.storage: MEMORY} — fast, single-proxy. Default.</li>
 *   <li>{@code network-sessions.storage: REDIS}  — persisted, multi-proxy / HA setup.</li>
 * </ul>
 *
 * <p>Lifecycle:
 * <ol>
 *   <li>Player authenticates → {@link #markAuthenticated(UUID, String)} is called.</li>
 *   <li>Player switches sub-servers → proxy verifies via {@link #isAuthenticated(UUID)}.</li>
 *   <li>Player disconnects from the network → {@link #invalidateSession(UUID)} is called immediately.</li>
 *   <li>Safety fallback: sessions expire automatically after the configured timeout (handled by Redis TTL
 *       in REDIS mode, or by the in-process {@link ScheduledExecutorService} in MEMORY mode).</li>
 * </ol>
 */
@Singleton
public class NetworkSessionManager {

    private final CraftersLogin plugin;
    private final SessionStore store;

    /** UUID → expiry scheduler handle (used only in MEMORY mode; Redis handles TTL natively) */
    private final ConcurrentHashMap<UUID, ScheduledFuture<?>> expiryTasks = new ConcurrentHashMap<>();

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "CraftersLogin-SessionExpiry");
        t.setDaemon(true);
        return t;
    });

    private final boolean redisMode;

    @Inject
    public NetworkSessionManager(CraftersLogin plugin) {
        this.plugin = plugin;

        String storageType = plugin.getConfig().getString("network-sessions.storage", "MEMORY").toUpperCase();
        if (storageType.equals("REDIS")) {
            SessionStore redisStore;
            try {
                redisStore = new RedisSessionStore(plugin);
            } catch (Exception e) {
                plugin.getLogger().severe("[Redis] Failed to connect. Falling back to MEMORY store. Error: " + e.getMessage());
                redisStore = new MemorySessionStore();
            }
            this.store = redisStore;
            this.redisMode = (store instanceof RedisSessionStore);
        } else {
            this.store = new MemorySessionStore();
            this.redisMode = false;
        }

        plugin.getLogger().info("[NetworkSession] Storage backend: " + (redisMode ? "REDIS" : "MEMORY"));
    }

    // =========================================================================
    // Public API
    // =========================================================================

    /**
     * Marks a player as network-authenticated and starts their session expiry timer.
     */
    public void markAuthenticated(UUID uuid, String ip) {
        if (!isNetworkSessionsEnabled()) return;

        long timeoutMinutes = plugin.getConfig().getLong("network-sessions.fallback-timeout-minutes", 60);

        if (redisMode) {
            // Redis handles TTL natively via SETEX
            store.put(uuid, ip, timeoutMinutes * 60L);
        } else {
            store.put(uuid, ip, -1);
            scheduleMemoryExpiry(uuid, timeoutMinutes);
        }

        plugin.getLogger().fine("[NetworkSession] Session started for " + uuid + " from " + ip);
    }

    /**
     * Returns {@code true} if the player has an active network session.
     */
    public boolean isAuthenticated(UUID uuid) {
        return store.contains(uuid);
    }

    /**
     * Returns the IP that was used during authentication, or {@code null} if no session exists.
     */
    public String getAuthenticatedIp(UUID uuid) {
        return store.get(uuid);
    }

    /**
     * Immediately destroys a player's network session (called on network disconnect).
     */
    public void invalidateSession(UUID uuid) {
        String removed = store.get(uuid);
        if (removed != null) {
            store.remove(uuid);
            cancelMemoryExpiry(uuid);
            plugin.getLogger().fine("[NetworkSession] Session invalidated for " + uuid);
        }
    }

    /**
     * Refreshes the expiry timer for an existing session (called on sub-server switch).
     */
    public void refreshSession(UUID uuid) {
        if (!isAuthenticated(uuid)) return;
        String ip = store.get(uuid);
        if (ip == null) return;

        long timeoutMinutes = plugin.getConfig().getLong("network-sessions.fallback-timeout-minutes", 60);

        if (redisMode) {
            store.put(uuid, ip, timeoutMinutes * 60L);
        } else {
            cancelMemoryExpiry(uuid);
            scheduleMemoryExpiry(uuid, timeoutMinutes);
        }

        plugin.getLogger().fine("[NetworkSession] Session refreshed for " + uuid);
    }

    /**
     * Destroys all active sessions and releases resources (called on plugin disable).
     */
    public void shutdown() {
        expiryTasks.values().forEach(f -> f.cancel(false));
        expiryTasks.clear();
        scheduler.shutdownNow();
        store.shutdown();
        plugin.getLogger().info("[NetworkSession] All sessions cleared and resources released.");
    }

    /**
     * Returns the total number of active network sessions.
     */
    public int getActiveSessionCount() {
        return store.size();
    }

    // =========================================================================
    // Internal helpers
    // =========================================================================

    private void scheduleMemoryExpiry(UUID uuid, long timeoutMinutes) {
        ScheduledFuture<?> future = scheduler.schedule(() -> {
            store.remove(uuid);
            expiryTasks.remove(uuid);
            plugin.getLogger().fine("[NetworkSession] Session expired (timeout) for " + uuid);
        }, timeoutMinutes, TimeUnit.MINUTES);
        expiryTasks.put(uuid, future);
    }

    private void cancelMemoryExpiry(UUID uuid) {
        ScheduledFuture<?> future = expiryTasks.remove(uuid);
        if (future != null) {
            future.cancel(false);
        }
    }

    private boolean isNetworkSessionsEnabled() {
        return plugin.getConfig().getBoolean("network-sessions.enabled", true);
    }
}
