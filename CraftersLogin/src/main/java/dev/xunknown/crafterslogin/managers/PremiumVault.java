package dev.xunknown.crafterslogin.managers;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.crafterslogin.CraftersLogin;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

/**
 * PremiumVault - Handles Mojang API lookups for premium account verification
 * Based on nLogin/FastLogin architecture
 */
public class PremiumVault {
    private final CraftersLogin plugin;
    private static final String MOJANG_API_URL = "https://api.mojang.com/users/profiles/minecraft/";
    
    public PremiumVault(CraftersLogin plugin) {
        this.plugin = plugin;
    }
    
    /**
     * Check if a username exists as a premium Minecraft account
     * @param username The Minecraft username to check
     * @return CompletableFuture with Optional containing the Mojang UUID if premium
     */
    public CompletableFuture<Optional<UUID>> checkPremium(String username) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                URL url = new URL(MOJANG_API_URL + username);
                HttpURLConnection conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                
                int responseCode = conn.getResponseCode();
                
                if (responseCode == 200) {
                    // Name exists as premium
                    BufferedReader reader = new BufferedReader(new InputStreamReader(conn.getInputStream()));
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    reader.close();
                    
                    // Parse JSON response
                    JsonObject json = JsonParser.parseString(response.toString()).getAsJsonObject();
                    String id = json.get("id").getAsString();
                    
                    // Convert to UUID (add dashes)
                    UUID uuid = parseUUID(id);
                    return Optional.of(uuid);
                    
                } else if (responseCode == 204) {
                    // Name does not exist (not premium)
                    return Optional.empty();
                } else {
                    plugin.getLogger().warning("Mojang API returned code " + responseCode + " for user " + username);
                    return Optional.empty();
                }
                
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "Failed to check premium status for " + username, e);
                return Optional.empty();
            }
        });
    }
    
    /**
     * Convert Mojang's UUID string (without dashes) to Java UUID
     */
    private UUID parseUUID(String id) {
        // Mojang returns UUID without dashes, we need to add them
        if (id.length() == 32) {
            return UUID.fromString(id.substring(0, 8) + "-" + 
                                    id.substring(8, 12) + "-" + 
                                    id.substring(12, 16) + "-" + 
                                    id.substring(16, 20) + "-" + 
                                    id.substring(20));
        }
        return UUID.fromString(id);
    }
}
