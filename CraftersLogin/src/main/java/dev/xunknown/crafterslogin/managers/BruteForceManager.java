package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * BruteForceManager — Tracks failed login attempts per IP and applies dynamic temporary or permanent bans.
 */
public class BruteForceManager {

    private final CraftersLogin plugin;
    
    // IP -> Failed attempts
    private final Map<String, Integer> failedAttempts = new ConcurrentHashMap<>();
    
    // IP -> Ban expiration timestamp (Long.MAX_VALUE for perm ban)
    private final Map<String, Long> bannedIps = new ConcurrentHashMap<>();

    public BruteForceManager(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    /**
     * Checks if the IP is currently banned from logging in.
     * @return The error message key to display, or null if allowed.
     */
    public String checkIp(String ip) {
        if (!plugin.getConfig().getBoolean("security.brute-force.enabled", true)) {
            return null;
        }

        if (bannedIps.containsKey(ip)) {
            long expireTime = bannedIps.get(ip);
            if (System.currentTimeMillis() > expireTime) {
                // Ban expired
                bannedIps.remove(ip);
                failedAttempts.remove(ip);
                return null;
            } else {
                if (expireTime == Long.MAX_VALUE) {
                    return "security.brute-force-perm-ban";
                } else {
                    return "security.brute-force-temp-ban";
                }
            }
        }
        return null;
    }

    /**
     * Checks if the IP has any failed attempts on record.
     */
    public boolean hasFailedAttempts(String ip) {
        return failedAttempts.getOrDefault(ip, 0) > 0;
    }

    /**
     * Records a failed login attempt for an IP.
     */
    public void recordFailedAttempt(String ip) {
        if (!plugin.getConfig().getBoolean("security.brute-force.enabled", true)) {
            return;
        }

        int attempts = failedAttempts.getOrDefault(ip, 0) + 1;
        failedAttempts.put(ip, attempts);

        int maxBeforeWarn = plugin.getConfig().getInt("security.brute-force.max-attempts-before-warning", 3);
        int tempBanMins = plugin.getConfig().getInt("security.brute-force.minutes-ban-after-5-fails", 5);
        boolean permBan = plugin.getConfig().getBoolean("security.brute-force.perm-ban-after-10-fails", true);

        if (attempts >= 10 && permBan) {
            bannedIps.put(ip, Long.MAX_VALUE);
            plugin.getLogger().warning("[Security] IP " + ip + " permanently banned for brute force (10+ fails).");
        } else if (attempts >= 5) {
            long expire = System.currentTimeMillis() + (tempBanMins * 60L * 1000L);
            bannedIps.put(ip, expire);
            plugin.getLogger().warning("[Security] IP " + ip + " temporarily banned for " + tempBanMins + " mins (5+ fails).");
        } else if (attempts >= maxBeforeWarn) {
            plugin.getLogger().info("[Security] IP " + ip + " has failed " + attempts + " times.");
        }
    }

    /**
     * Clears failed attempts for an IP (call on successful login).
     */
    public void recordSuccessfulLogin(String ip) {
        failedAttempts.remove(ip);
    }
    
    /**
     * Gets the remaining minutes of a ban.
     */
    public long getRemainingMinutes(String ip) {
        if (bannedIps.containsKey(ip)) {
            long expire = bannedIps.get(ip);
            if (expire == Long.MAX_VALUE) return -1;
            long remaining = expire - System.currentTimeMillis();
            return remaining / (60L * 1000L) + 1; // Round up
        }
        return 0;
    }
}
