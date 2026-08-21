package dev.xunknown.crafterslogin.services;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class DiscordWebhookService {

    private final CraftersLogin plugin;
    private final String webhookUrl;
    private final boolean enabled;

    public DiscordWebhookService(CraftersLogin plugin) {
        this.plugin = plugin;
        this.webhookUrl = plugin.getConfig().getString("discord.webhook-url", "");
        this.enabled = plugin.getConfig().getBoolean("discord.enabled", false);
    }

    public boolean isEnabled() {
        return enabled && !webhookUrl.isEmpty();
    }

    public void sendMessage(String title, String description, int colorHex) {
        if (!isEnabled()) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                URL url = new URL(webhookUrl);
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("POST");
                connection.setRequestProperty("Content-Type", "application/json");
                connection.setRequestProperty("User-Agent", "CraftersLogin-Plugin");
                connection.setDoOutput(true);

                // Simple JSON payload construction
                String jsonPayload = "{"
                        + "\"username\": \"CraftersLogin\","
                        + "\"avatar_url\": \"https://crafatar.com/avatars/606e2ff0ed7748429d6ce1d3321c7838\"," // Example avatar (Steve/Auth)
                        + "\"embeds\": [{"
                        + "\"title\": \"" + escapeJson(title) + "\","
                        + "\"description\": \"" + escapeJson(description) + "\","
                        + "\"color\": " + colorHex
                        + "}]"
                        + "}";

                try (OutputStream os = connection.getOutputStream()) {
                    byte[] input = jsonPayload.getBytes(StandardCharsets.UTF_8);
                    os.write(input, 0, input.length);
                }

                int responseCode = connection.getResponseCode();
                if (responseCode < 200 || responseCode >= 300) {
                    plugin.getLogger().warning("Failed to send Discord Webhook: HTTP " + responseCode);
                }

            } catch (Exception e) {
                plugin.getLogger().warning("Error sending Discord Webhook: " + e.getMessage());
            }
        });
    }

    private String escapeJson(String input) {
        if (input == null) return "";
        return input.replace("\"", "\\\"").replace("\n", "\\n");
    }
}
