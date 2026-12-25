package dev.xunknown.crafterslogin.utils;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Async Mojang API client built on Java 17+ {@link HttpClient} with 5-minute TTL caching.
 */
public class MojangAPI {
    private static final Gson GSON = new Gson();
    private static final String PROFILE_URL = "https://api.mojang.com/users/profiles/minecraft/";
    private static final long CACHE_TTL_MS = 5 * 60 * 1000L;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .build();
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
        if (username == null || username.isBlank()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        String cleanName = username.trim();
        String key = cleanName.toLowerCase();
        CacheEntry cached = cache.get(key);
        if (cached != null && !cached.isExpired()) {
            return CompletableFuture.completedFuture(cached.uuid);
        }

        URI uri = URI.create(PROFILE_URL + URLEncoder.encode(cleanName, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .header("User-Agent", "CraftersLogin/3.1")
                .GET()
                .build();

        return httpClient.sendAsync(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8))
                .thenApply(response -> {
                    int code = response.statusCode();
                    if (code == 204 || code == 404) {
                        cache.put(key, new CacheEntry(Optional.empty()));
                        return Optional.<UUID>empty();
                    }
                    if (code != 200 || response.body() == null || response.body().isBlank()) {
                        return Optional.<UUID>empty();
                    }
                    JsonObject json = GSON.fromJson(response.body(), JsonObject.class);
                    if (json != null && json.has("id")) {
                        UUID uuid = fromUndashedUUID(json.get("id").getAsString());
                        cache.put(key, new CacheEntry(Optional.of(uuid)));
                        return Optional.of(uuid);
                    }
                    return Optional.<UUID>empty();
                })
                .exceptionally(ex -> Optional.empty());
    }

    private static UUID fromUndashedUUID(String undashed) {
        if (undashed.length() != 32) {
            return UUID.fromString(undashed);
        }
        String dashed = undashed.substring(0, 8) + "-"
                + undashed.substring(8, 12) + "-"
                + undashed.substring(12, 16) + "-"
                + undashed.substring(16, 20) + "-"
                + undashed.substring(20);
        return UUID.fromString(dashed);
    }
}
