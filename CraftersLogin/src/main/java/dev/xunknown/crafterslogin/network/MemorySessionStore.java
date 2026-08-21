package dev.xunknown.crafterslogin.network;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory session store. Fast, zero-dependency, single-proxy only.
 * When running multiple proxies or for high-availability, use RedisSessionStore instead.
 */
public class MemorySessionStore implements SessionStore {

    private final ConcurrentHashMap<UUID, String> sessions = new ConcurrentHashMap<>();

    @Override
    public void put(UUID uuid, String ip, long ttlSeconds) {
        sessions.put(uuid, ip);
        // TTL is handled externally by NetworkSessionManager's ScheduledExecutorService
    }

    @Override
    public String get(UUID uuid) {
        return sessions.get(uuid);
    }

    @Override
    public void remove(UUID uuid) {
        sessions.remove(uuid);
    }

    @Override
    public boolean contains(UUID uuid) {
        return sessions.containsKey(uuid);
    }

    @Override
    public int size() {
        return sessions.size();
    }

    @Override
    public void shutdown() {
        sessions.clear();
    }
}
