package dev.xunknown.crafterslogin.velocity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mojang API client for premium verification
 * Includes local cache with 5-minute TTL
 */
public class MojangAPI {
    private static final String MOJANG_API_URL = "https://api.mojang.com/users/profiles/minecraft/";
    private static final long CACHE_TTL_MS = 5 * 60 * 1000; // 5 minutes
    
    private final ConcurrentHashMap<String, CacheEntry> cache = new ConcurrentHashMap<>();
    
    private static class CacheEntry {
        final Optional<UUID> uuid;
        final long timestamp;
        
        CacheEntry(Optional<UUID> uuid) {
            this.uuid = uuid;
            this.timestamp = System.currentTimeMillis();
        }
        
        boolean isExpired() {
            return System.currentTimeMillis() - timestamp > CACHE_TTL_MS;
        }
    }
    
    /**
     * Check if a username is premium (exists in Mojang database)
     * Returns the Mojang UUID if premium, empty if not
     */
    public CompletableFuture<Optional<UUID>> getUUID(String username) {
        // Check cache first
        CacheEntry cached = cache.get(username.toLowerCase());
        if (cached != null && !cached.isExpired()) {
            return CompletableFuture.completedFuture(cached.uuid);
        }
        
        return CompletableFuture.supplyAsync(() -> {
            try {
                URL url = new URL(MOJANG_API_URL + username);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                
                int responseCode = conn.getResponseCode();
                
                if (responseCode == 200) {
                    // Parse JSON response
                    try (InputStreamReader reader = new InputStreamReader(conn.getInputStream())) {
                        JsonObject json = JsonParser.parseReader(reader).getAsJsonObject();
                        String id = json.get("id").getAsString();
                        
                        // Convert to UUID format (add dashes)
                        UUID uuid = parseUUID(id);
                        
                        // Cache result
                        cache.put(username.toLowerCase(), new CacheEntry(Optional.of(uuid)));
                        return Optional.of(uuid);
                    }
                } else if (responseCode == 204) {
                    // No content - username not found (not premium)
                    cache.put(username.toLowerCase(), new CacheEntry(Optional.empty()));
                    return Optional.empty();
                } else {
                    // API error - fail safe: assume not premium
                    return Optional.empty();
                }
            } catch (Exception e) {
                // Network error - fail safe
                return Optional.empty();
            }
        });
    }
    
    /**
     * Parse UUID from Mojang format (no dashes) to standard format
     */
    private UUID parseUUID(String id) {
        if (id.length() == 32) {
            // Add dashes: 8-4-4-4-12
            String formatted = id.substring(0, 8) + "-" +
                             id.substring(8, 12) + "-" +
                             id.substring(12, 16) + "-" +
                             id.substring(16, 20) + "-" +
                             id.substring(20);
            return UUID.fromString(formatted);
        }
        return UUID.fromString(id);
    }
    
    public void clearCache() {
        cache.clear();
    }
}
