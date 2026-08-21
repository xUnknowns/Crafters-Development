package dev.crafters.ads.hook;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import javax.net.ssl.HttpsURLConnection;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class DiscordWebhook {

    private final String url;
    private final String botName;
    private final String avatarUrl;

    public DiscordWebhook(String url, String botName, String avatarUrl) {
        this.url = url;
        this.botName = botName;
        this.avatarUrl = avatarUrl;
    }

    public void sendEmbed(Plugin plugin, String title, String description, String colorHex, String footerText) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                URL endpoint = new URL(url);
                HttpsURLConnection connection = (HttpsURLConnection) endpoint.openConnection();
                connection.addRequestProperty("Content-Type", "application/json");
                connection.addRequestProperty("User-Agent", "CraftersAds");
                connection.setDoOutput(true);
                connection.setRequestMethod("POST");

                // Convert hex color (e.g. #FFFFFF) to integer
                int color = 16777215; // default white
                if (colorHex != null && colorHex.startsWith("#") && colorHex.length() == 7) {
                    try {
                        color = Integer.parseInt(colorHex.substring(1), 16);
                    } catch (NumberFormatException ignored) {}
                }

                String jsonPayload = "{"
                        + "\"username\": \"" + escape(botName) + "\","
                        + "\"avatar_url\": \"" + escape(avatarUrl) + "\","
                        + "\"embeds\": [{"
                        + "\"title\": \"" + escape(title) + "\","
                        + "\"description\": \"" + escape(description) + "\","
                        + "\"color\": " + color + ","
                        + "\"footer\": {\"text\": \"" + escape(footerText) + "\"}"
                        + "}]"
                        + "}";

                try (OutputStream os = connection.getOutputStream()) {
                    os.write(jsonPayload.getBytes(StandardCharsets.UTF_8));
                    os.flush();
                }
                connection.getInputStream().close();
                connection.disconnect();
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to send Discord webhook: " + e.getMessage());
            }
        });
    }

    private String escape(String text) {
        if (text == null) return "";
        return text.replace("\"", "\\\"").replace("\n", "\\n");
    }
}
