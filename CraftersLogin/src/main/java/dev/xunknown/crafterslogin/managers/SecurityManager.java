package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;

import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

public class SecurityManager {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final Map<String, Integer> ipAccountCounts;
    private final Map<String, Integer> ipFailedAttempts;

    public SecurityManager(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.ipAccountCounts = new ConcurrentHashMap<>();
        this.ipFailedAttempts = new ConcurrentHashMap<>();
    }

    public boolean canRegister(String ip) {
        if (!plugin.getConfig().getBoolean("security.anti-alts.enabled", true)) {
            return true;
        }

        // Check whitelist
        java.util.List<String> whitelist = plugin.getConfig().getStringList("security.anti-alts.whitelisted-ips");
        if (whitelist.contains(ip)) {
            return true;
        }

        int maxAccounts = plugin.getConfig().getInt("security.anti-alts.max-accounts-per-ip", 3);
        if (maxAccounts <= 0) return true;

        Integer count = ipAccountCounts.get(ip);
        if (count != null && count >= maxAccounts) {
            return false;
        }

        // Check database efficiently
        try {
            int dbCount = database.getAccountCountByIp(ip);
            ipAccountCounts.put(ip, dbCount);
            return dbCount < maxAccounts;
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to check account count", e);
            return false;
        }
    }

    public void recordRegistration(String ip) {
        ipAccountCounts.merge(ip, 1, (a, b) -> a + b);
    }

    public void recordFailedLogin(String ip) {
        int attempts = ipFailedAttempts.getOrDefault(ip, 0) + 1;
        ipFailedAttempts.put(ip, attempts);
    }

    public void resetFailedLogins(String ip) {
        ipFailedAttempts.remove(ip);
    }

    public int getRemainingAttempts(String ip) {
        int maxAttempts = plugin.getConfig().getInt("security.max-failed-attempts", 5);
        int current = ipFailedAttempts.getOrDefault(ip, 0);
        return Math.max(0, maxAttempts - current);
    }

    public boolean isValidName(String name) {
        if (name == null || name.isEmpty()) return false;
        if (name.length() > 16) return false;
        return name.matches("^[a-zA-Z0-9_]+$");
    }

    public boolean checkBruteForce(String ip, UUID uuid) {
        int maxAttempts = plugin.getConfig().getInt("security.max-failed-attempts", 5);
        int currentAttempts = ipFailedAttempts.getOrDefault(ip, 0);

        return currentAttempts >= maxAttempts;
    }
}
