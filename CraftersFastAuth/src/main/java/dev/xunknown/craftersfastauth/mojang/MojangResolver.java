package dev.xunknown.craftersfastauth.mojang;

import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * Lightweight resolver to check Mojang's session server.
 */
public class MojangResolver {

    private static final String SESSION_URL = "https://sessionserver.mojang.com/session/minecraft/hasJoined?username=%s&serverId=%s";
    private final Gson gson = new Gson();

    public Optional<Verification> hasJoined(String username, String serverId, InetAddress hostIp) {
        try {
            String urlStr = String.format(SESSION_URL, 
                    URLEncoder.encode(username, StandardCharsets.UTF_8.name()), 
                    URLEncoder.encode(serverId, StandardCharsets.UTF_8.name()));

            if (hostIp != null) {
                urlStr += "&ip=" + URLEncoder.encode(hostIp.getHostAddress(), StandardCharsets.UTF_8.name());
            }

            URL url = new URL(urlStr);
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setReadTimeout(5000);
            conn.setConnectTimeout(5000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "CraftersFastAuth");

            int responseCode = conn.getResponseCode();

            if (responseCode == 200) {
                try (InputStreamReader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                    JsonObject response = gson.fromJson(reader, JsonObject.class);
                    if (response != null && response.has("id") && response.has("name")) {
                        String idStr = response.get("id").getAsString();
                        String name = response.get("name").getAsString();
                        
                        // Mojang returns UUID without dashes
                        UUID uuid = UUID.fromString(
                            idStr.replaceFirst("(\\w{8})(\\w{4})(\\w{4})(\\w{4})(\\w{12})", "$1-$2-$3-$4-$5")
                        );
                        
                        return Optional.of(new Verification(uuid, name));
                    }
                }
                // Session rejected (e.g., 204 No Content)
            }
        } catch (Exception ignored) {
        }
        return Optional.empty();
    }
}
