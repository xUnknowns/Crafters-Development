package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.models.SessionData;
import org.bukkit.Bukkit;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class SessionManager {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final Map<UUID, SessionData> activeSessions;
    private final Map<UUID, Long> loginAttempts;
    private final Map<UUID, Integer> failedAttempts;

    public SessionManager(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.activeSessions = new ConcurrentHashMap<>();
        this.loginAttempts = new ConcurrentHashMap<>();
        this.failedAttempts = new ConcurrentHashMap<>();
    }

    public boolean isAuthenticated(UUID uuid) {
        return activeSessions.containsKey(uuid);
    }

    public void createSession(UUID uuid, String ip) {
        int duration = plugin.getConfig().getInt("session.duration", 10);
        long expiresAt = duration > 0 ? System.currentTimeMillis() + (duration * 60000L) : Long.MAX_VALUE;

        SessionData session = new SessionData(uuid, UUID.randomUUID().toString(), ip,
            System.currentTimeMillis(), expiresAt);

        // Save to database
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                database.createSession(session);
                database.updateLastSeen(uuid, ip);
                database.updateTotalLogins(uuid);
                database.resetFailedAttempts(uuid);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to create session", e);
            }
        });

        activeSessions.put(uuid, session);
        failedAttempts.remove(uuid);
        loginAttempts.remove(uuid);
    }

    public void removeSession(UUID uuid) {
        activeSessions.remove(uuid);

        // Only run async task if plugin is still enabled
        if (plugin.isEnabled()) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    database.deleteSession(uuid);
                } catch (SQLException e) {
                    plugin.getLogger().log(Level.SEVERE, "Failed to delete session", e);
                }
            });
        } else {
            // Synchronous deletion during plugin disable
            try {
                database.deleteSession(uuid);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to delete session", e);
            }
        }
    }

    public Optional<SessionData> getSession(UUID uuid) {
        // Check memory first
        SessionData session = activeSessions.get(uuid);
        if (session != null) {
            if (session.isExpired()) {
                activeSessions.remove(uuid);
                return Optional.empty();
            }
            return Optional.of(session);
        }
        return Optional.empty();
    }

    public boolean tryRestoreSession(UUID uuid, String ip) {
        // Check memory
        SessionData session = activeSessions.get(uuid);
        if (session != null && !session.isExpired()) {
            boolean sameIpOnly = plugin.getConfig().getBoolean("session.same-ip-only", true);
            if (!sameIpOnly || session.getIp().equals(ip)) {
                return true;
            }
        }
        return false;
    }

    public void recordFailedAttempt(UUID uuid) {
        int attempts = failedAttempts.getOrDefault(uuid, 0) + 1;
        failedAttempts.put(uuid, attempts);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                database.incrementFailedAttempts(uuid);
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Failed to increment attempts", e);
            }
        });
    }

    public int getFailedAttempts(UUID uuid) {
        return failedAttempts.getOrDefault(uuid, 0);
    }

    public void recordLoginAttempt(UUID uuid) {
        loginAttempts.put(uuid, System.currentTimeMillis());
    }

    public Long getLoginAttemptTime(UUID uuid) {
        return loginAttempts.get(uuid);
    }

    public void cleanupExpiredSessions() {
        activeSessions.entrySet().removeIf(entry -> {
            if (entry.getValue().isExpired()) {
                // Sync: remove from the plugin's in-memory auth map so online players
                // with expired sessions are forced to re-authenticate.
                plugin.removeAuthenticated(entry.getKey());
                return true;
            }
            return false;
        });
    }
}
