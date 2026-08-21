package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

public class RecoveryManager {
    
    // Key: username (lowercase), Value: RecoveryRequest (PIN + Expiry)
    private final Map<String, RecoveryRequest> pendingRecoveries = new ConcurrentHashMap<>();
    
    private static final long EXPIRY_TIME_MS = 10 * 60 * 1000L; // 10 minutes

    public RecoveryManager(CraftersLogin plugin) {
        
        // Cleanup task every minute
        plugin.getServer().getScheduler().runTaskTimerAsynchronously(plugin, () -> {
            long now = System.currentTimeMillis();
            pendingRecoveries.entrySet().removeIf(entry -> now > entry.getValue().expiresAt);
        }, 1200L, 1200L);
    }

    /**
     * Generates a 6-digit PIN for the given username and stores it.
     */
    public String generateRecoveryPin(String username) {
        String pin = String.format("%06d", ThreadLocalRandom.current().nextInt(1000000));
        pendingRecoveries.put(username.toLowerCase(), new RecoveryRequest(pin, System.currentTimeMillis() + EXPIRY_TIME_MS));
        return pin;
    }

    /**
     * Validates a PIN for a username. If valid, it removes it from pending.
     */
    public boolean validateRecoveryPin(String username, String pin) {
        String lowerUser = username.toLowerCase();
        RecoveryRequest req = pendingRecoveries.get(lowerUser);
        if (req != null && req.pin.equals(pin) && System.currentTimeMillis() <= req.expiresAt) {
            pendingRecoveries.remove(lowerUser);
            return true;
        }
        return false;
    }
    
    public void clearPending(String username) {
        pendingRecoveries.remove(username.toLowerCase());
    }

    private static class RecoveryRequest {
        final String pin;
        final long expiresAt;

        RecoveryRequest(String pin, long expiresAt) {
            this.pin = pin;
            this.expiresAt = expiresAt;
        }
    }
}
