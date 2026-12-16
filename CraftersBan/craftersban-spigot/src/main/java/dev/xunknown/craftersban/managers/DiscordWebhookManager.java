package dev.xunknown.craftersban.managers;

import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.utils.TimeFormatter;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class DiscordWebhookManager {

    private final CraftersBan plugin;
    private YamlConfiguration discordConfig;

    @Inject
    public DiscordWebhookManager(CraftersBan plugin) {
        this.plugin = plugin;
        load();
    }

    // Rule 10: reload() re-reads discord.yml from disk
    public void reload() {
        load();
    }

    // Rule 1: load discord.yml from plugins/CraftersBan/discord.yml
    private void load() {
        File file = new File(plugin.getDataFolder(), "discord.yml");
        if (!file.exists()) {
            plugin.saveResource("discord.yml", false);
        }

        try (InputStream mergeStream = plugin.getResource("discord.yml")) {
            if (mergeStream != null) {
                dev.xunknown.craftersban.config.YamlFileUpdater.mergeMissingKeys(
                    file.toPath(), mergeStream, java.util.Set.of(), null);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("[Discord] Could not update missing keys in discord.yml: " + e.getMessage());
        }

        discordConfig = YamlConfiguration.loadConfiguration(file);

        // Merge JAR defaults so missing keys fall back gracefully
        InputStream defaultStream = plugin.getResource("discord.yml");
        if (defaultStream != null) {
            YamlConfiguration defaults =
                YamlConfiguration.loadConfiguration(new InputStreamReader(defaultStream, StandardCharsets.UTF_8));
            discordConfig.setDefaults(defaults);
        }
    }

    // Rule 9: send via CompletableFuture.runAsync â€” NEVER block the main thread
    public void sendAsync(String type, Punishment punishment, CommandSender sender) {
        // Rule 3a: skip if global discord.enabled is false
        if (!discordConfig.getBoolean("discord.enabled", false)) return;

        String sectionPath = "notifications." + type;

        // Rule 3b: skip if this notification type is disabled
        if (!discordConfig.getBoolean(sectionPath + ".enabled", false)) return;

        // Rule 3c: skip if webhook-url is empty
        String webhookUrl = discordConfig.getString(sectionPath + ".webhook-url", "");
        if (webhookUrl == null || webhookUrl.trim().isEmpty()) return;

        final String finalUrl = webhookUrl;

        CompletableFuture.runAsync(() -> {
            try {
                String json = buildPayload(sectionPath, punishment);
                postWebhook(finalUrl, json);
            } catch (Exception e) {
                plugin.getLogger().warning("[Discord] Webhook error for '" + type + "': " + e.getMessage());
            }
        });
    }

    // Build the full Discord webhook JSON payload
    private String buildPayload(String sectionPath, Punishment p) {
        String username  = discordConfig.getString("discord.username",   "CraftersBan");
        String avatarUrl = p.getUuid() != null ? "https://mc-heads.net/avatar/" + p.getUuid().toString() : "https://mc-heads.net/avatar/Steve";

        String embedJson = buildEmbed(sectionPath, p);

        StringBuilder payload = new StringBuilder("{");
        payload.append("\"username\":").append(jsonStr(username));
        if (avatarUrl != null && !avatarUrl.isEmpty()) {
            payload.append(",\"avatar_url\":").append(jsonStr(avatarUrl));
        }
        payload.append(",\"embeds\":[").append(embedJson).append("]}");
        return payload.toString();
    }

    // Build the embed JSON object
    private String buildEmbed(String sectionPath, Punishment p) {
        String title     = discordConfig.getString(sectionPath + ".embed.title",     "Punishment");
        String colorHex  = discordConfig.getString(sectionPath + ".embed.color",     "#FF0000");
        String footer    = discordConfig.getString(sectionPath + ".embed.footer",    "CraftersBan");
        boolean thumbnail = discordConfig.getBoolean(sectionPath + ".embed.thumbnail", false);
        boolean timestamp = discordConfig.getBoolean(sectionPath + ".embed.timestamp", true);

        // Rule 6: convert hex #RRGGBB to decimal integer
        int colorDecimal;
        try {
            colorDecimal = Integer.parseInt(colorHex.replace("#", ""), 16);
        } catch (NumberFormatException e) {
            colorDecimal = 16711680; // fallback: red
        }

        // Replace placeholders in footer (Rule 5)
        footer = replacePlaceholders(footer, p);

        // Rule 4: build fields JSON from the fields list
        List<?> fieldsList = discordConfig.getList(sectionPath + ".embed.fields");
        StringBuilder fieldsJson = new StringBuilder();
        if (fieldsList != null) {
            for (Object entry : fieldsList) {
                if (!(entry instanceof Map)) continue;
                Map<?, ?> field  = (Map<?, ?>) entry;
                String name      = replacePlaceholders(asString(field.get("name")),   p);
                String value     = replacePlaceholders(asString(field.get("value")),  p);
                boolean inline   = Boolean.parseBoolean(asString(field.get("inline")));
                if (fieldsJson.length() > 0) fieldsJson.append(",");
                fieldsJson.append("{")
                    .append("\"name\":").append(jsonStr(name)).append(",")
                    .append("\"value\":").append(jsonStr(value)).append(",")
                    .append("\"inline\":").append(inline)
                    .append("}");
            }
        }

        // Assemble embed JSON
        StringBuilder embed = new StringBuilder("{");
        embed.append("\"title\":").append(jsonStr(title));
        embed.append(",\"color\":").append(colorDecimal);
        embed.append(",\"footer\":{\"text\":").append(jsonStr(footer)).append("}");

        // Rule 7: thumbnail = mc-heads.net avatar for the punished player's UUID
        if (thumbnail && p.getUuid() != null) {
            String thumbUrl = "https://mc-heads.net/avatar/" + p.getUuid().toString();
            embed.append(",\"thumbnail\":{\"url\":").append(jsonStr(thumbUrl)).append("}");
        }

        // Rule 8: ISO-8601 timestamp
        if (timestamp) {
            embed.append(",\"timestamp\":\"").append(Instant.now().toString()).append("\"");
        }

        if (fieldsJson.length() > 0) {
            embed.append(",\"fields\":[").append(fieldsJson).append("]");
        }

        embed.append("}");
        return embed.toString();
    }

    // HTTP POST to the Discord webhook endpoint
    private void postWebhook(String webhookUrl, String json) throws IOException {
        URL url = new URL(webhookUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("POST");
        conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
        conn.setRequestProperty("User-Agent", "CraftersBan-Webhook/1.0");
        conn.setDoOutput(true);
        conn.setConnectTimeout(5000);
        conn.setReadTimeout(5000);

        try (OutputStream os = conn.getOutputStream()) {
            os.write(json.getBytes(StandardCharsets.UTF_8));
        }

        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            plugin.getLogger().warning("[Discord] Webhook returned HTTP " + code + " for URL: " + webhookUrl);
        }
        conn.disconnect();
    }

    // Rule 5: replace all supported placeholders
    private String replacePlaceholders(String text, Punishment p) {
        if (text == null) return "";

        String expires = (p.getEnd() <= 0 || p.isPermanent())
            ? "Permanent"
            : TimeFormatter.formatDate(p.getEnd());

        String duration = p.isPermanent()
            ? "Permanent"
            : TimeFormatter.formatDuration(p.getDuration());

        String serverName  = p.getServer() != null
            ? p.getServer()
            : plugin.getConfigManager().getServerName();
        String networkName = plugin.getConfigManager().getNetworkName();

        return text
            .replace("%craftersban_player%",      p.getName()       != null ? p.getName()              : "N/A")
            .replace("%craftersban_player_uuid%", p.getUuid()        != null ? p.getUuid().toString()   : "N/A")
            .replace("%craftersban_staff%",       p.getStaffName()   != null ? p.getStaffName()         : "CONSOLE")
            .replace("%craftersban_reason%",      p.getReason()      != null ? p.getReason()            : "N/A")
            .replace("%craftersban_duration%",    duration)
            .replace("%craftersban_expires%",     expires)
            .replace("%craftersban_id%",          String.valueOf(p.getTypeId()))
            .replace("%craftersban_server%",      serverName)
            .replace("%craftersban_network%",     networkName)
            .replace("%craftersban_ip%",          p.getIp()          != null ? p.getIp()               : "N/A")
            .replace("%craftersban_date%",        p.getStart() > 0   ? TimeFormatter.formatDate(p.getStart()) : "N/A")
            .replace("%craftersban_time%",        p.getStart() > 0   ? TimeFormatter.formatTime(p.getStart()) : "N/A");
    }

    // Escape a string for embedding in JSON
    private String jsonStr(String value) {
        if (value == null) return "\"\"";
        return "\""
            + value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t")
            + "\"";
    }

    private String asString(Object obj) {
        return obj != null ? obj.toString() : "";
    }
}
