package dev.xunknown.crafterslogin.velocity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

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
 * Async Mojang API client for Proxy mode using Java 17+ {@link HttpClient}.
 */
public class MojangAPI {
    private static final String MOJANG_API_URL = "https://api.mojang.com/users/profiles/minecraft/";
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

        URI uri = URI.create(MOJANG_API_URL + URLEncoder.encode(cleanName, StandardCharsets.UTF_8));
        HttpRequest request = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(5))
                .header("Accept", "application/json")
                .header("User-Agent", "CraftersLogin-Proxy/3.1")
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
                    JsonObject json = JsonParser.parseString(response.body()).getAsJsonObject();
                    if (json != null && json.has("id")) {
                        UUID uuid = parseUUID(json.get("id").getAsString());
                        cache.put(key, new CacheEntry(Optional.of(uuid)));
                        return Optional.of(uuid);
                    }
                    return Optional.<UUID>empty();
                })
                .exceptionally(ex -> Optional.empty());
    }

    private UUID parseUUID(String id) {
        if (id.length() == 32) {
            String formatted = id.substring(0, 8) + "-"
                    + id.substring(8, 12) + "-"
                    + id.substring(12, 16) + "-"
                    + id.substring(16, 20) + "-"
                    + id.substring(20);
            return UUID.fromString(formatted);
        }
        return UUID.fromString(id);
    }
}
