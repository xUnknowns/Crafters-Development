package dev.xunknown.crafterslogin.network;

import java.util.UUID;

/**
 * Abstraction over session storage backends (MEMORY or REDIS).
 * Each implementation must be thread-safe.
 */
public interface SessionStore {

    /**
     * Mark a player session as active.
     * @param uuid The player UUID.
     * @param ip   The authenticated IP address.
     * @param ttlSeconds Time-to-live in seconds. Use -1 for no expiry.
     */
    void put(UUID uuid, String ip, long ttlSeconds);

    /**
     * Retrieve the authenticated IP for a player, or null if not present / expired.
     */
    String get(UUID uuid);

    /**
     * Remove a player session.
     */
    void remove(UUID uuid);

    /**
     * Returns true if the player has an active session.
     */
    boolean contains(UUID uuid);

    /**
     * Returns the total number of active sessions.
     * (May be approximate for Redis in cluster mode.)
     */
    int size();

    /**
     * Clear all sessions and release any underlying resources (connections, threads).
     */
    void shutdown();
}
