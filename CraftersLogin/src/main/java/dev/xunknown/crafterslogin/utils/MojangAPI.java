package dev.xunknown.crafterslogin.utils;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mojang API client with 5-minute cache for rate limiting
 */
public class MojangAPI {
    private static final Gson gson = new Gson();
    private static final String PROFILE_URL = "https://api.mojang.com/users/profiles/minecraft/%s";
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

    public CompletableFuture<Optional<UUID>> getUUID(String username) {
        // Check cache first
        String key = username.toLowerCase();
        CacheEntry cached = cache.get(key);
        if (cached != null && !cached.isExpired()) {
            return CompletableFuture.completedFuture(cached.uuid);
        }
        
        return CompletableFuture.supplyAsync(() -> {
            try {
                URL url = new URL(String.format(PROFILE_URL, username));
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);

                int responseCode = conn.getResponseCode();
                if (responseCode == 204) {
                    // Not found - not a premium account
                    cache.put(key, new CacheEntry(Optional.empty()));
                    return Optional.empty();
                }
                if (responseCode != 200) {
                    return Optional.empty();
                }

                try (BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()))) {
                    JsonObject json = gson.fromJson(reader, JsonObject.class);
                    if (json != null && json.has("id")) {
                        String id = json.get("id").getAsString();
                        UUID uuid = fromUndashedUUID(id);
                        // Cache result
                        cache.put(key, new CacheEntry(Optional.of(uuid)));
                        return Optional.of(uuid);
                    }
                }
                return Optional.empty();
            } catch (Exception e) {
                return Optional.empty();
            }
        });
    }

    private static UUID fromUndashedUUID(String undashed) {
        if (undashed.length() != 32) {
            return UUID.fromString(undashed);
        }
        String dashed = undashed.substring(0, 8) + "-" +
                       undashed.substring(8, 12) + "-" +
                       undashed.substring(12, 16) + "-" +
                       undashed.substring(16, 20) + "-" +
                       undashed.substring(20);
        return UUID.fromString(dashed);
    }
}
