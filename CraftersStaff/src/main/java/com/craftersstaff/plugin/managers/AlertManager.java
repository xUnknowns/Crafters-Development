package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.plugin.utils.DiscordWebhook;
import com.craftersstaff.plugin.utils.EnvironmentType;
import com.craftersstaff.utils.MessageUtils;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import com.google.inject.Inject;
import com.google.inject.Singleton;

import java.awt.Color;
import java.io.IOException;
import java.util.Map;

/**
 * Renders the alerts the core asked for.
 *
 * <p>Every decision - whether a sample is worth an alert, how often it may repeat, who must read
 * it - lives in {@code alerts.rs}. This class only turns the resulting effect into a chat line and
 * a webhook, because {@code messages.yml} and {@code config.yml} are Java resources the core cannot
 * read.</p>
 *
 * <p>{@code audience} selects the channel: {@code staff} broadcasts locally and relays the line to
 * the rest of the network, {@code all} addresses the whole server, and {@code webhook} skips the
 * chat entirely.</p>
 */
@Singleton
public class AlertManager {

    /** Used when {@code messages.yml} has no entry for the key the core selected. */
    private static final String MINING_LOCAL_FALLBACK =
            "<#ff5555><b>[X-Ray]</b> <white>%player_name%</white> <gray>mining "
                    + "<white>%craftersstaff_block%</white> x%craftersstaff_amount%.</gray>";
    private static final String MINING_PROXY_FALLBACK =
            "<#ff5555><b>[X-Ray]</b> <gray>[%craftersstaff_server%]</gray> <white>%player_name%</white> "
                    + "<gray>mining <white>%craftersstaff_block%</white> x%craftersstaff_amount%.</gray>";
    private static final String TPS_LOCAL_FALLBACK = "&c[TPS] Server is lagging: &e%craftersstaff_tps% &cTPS";
    private static final String TPS_PROXY_FALLBACK =
            "&e[%craftersstaff_server%] &c[TPS] Server is lagging: &e%craftersstaff_tps% &cTPS";

    private static final String MINING = "mining";
    private static final String STAFF = "staff";
    private static final String ALL = "all";

    private final CraftersStaffPlugin plugin;

    @Inject
    public AlertManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Applies one {@code ALERT} effect.
     *
     * @param kind       {@code mining} or {@code tps}; picks the webhook template
     * @param audience   {@code staff}, {@code all} or {@code webhook}
     * @param permission permission the local broadcast targets
     * @param key        message key resolved against {@code messages.yml}
     * @param playerName subject name, or empty when the alert is not about one player
     * @param subject    the player the line is formatted for, used by PlaceholderAPI; may be null
     * @param values     the key/value pairs the core attached
     */
    public void deliver(String kind, String audience, String permission, String key,
                        String playerName, Player subject, Map<String, String> values) {
        boolean mining = MINING.equals(kind);
        String serverName = serverName();

        String fallback = mining
                ? (key.endsWith("-proxy") ? MINING_PROXY_FALLBACK : MINING_LOCAL_FALLBACK)
                : (plugin.getEnvironmentType() == EnvironmentType.PROXY ? TPS_PROXY_FALLBACK : TPS_LOCAL_FALLBACK);
        String line = MessageUtils.formatColors(subject, fill(template(key, fallback), playerName, values, serverName));

        if (STAFF.equals(audience)) {
            plugin.broadcastStaffMessage(permission, line, false);
            if (plugin.getStaffNetworkMessageListener() != null) {
                plugin.getStaffNetworkMessageListener().sendStaffBroadcast(permission, line, false);
            }
        } else if (ALL.equals(audience)) {
            // Bukkit.broadcastMessage is deprecated in favour of Adventure; an explicit send keeps
            // the same audience (players plus console) and works on every supported version.
            for (Player online : Bukkit.getOnlinePlayers()) {
                online.sendMessage(line);
            }
            Bukkit.getConsoleSender().sendMessage(line);
        }

        shipWebhook(kind, playerName, values, serverName);
    }

    /**
     * Sends the webhook for this alert, when the operator configured one.
     *
     * <p>This is the same {@code features.discord-webhook} block the freeze, clear-chat and report
     * paths already use, so an operator has one place to configure every alert.</p>
     */
    private void shipWebhook(String kind, String playerName, Map<String, String> values, String serverName) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        String event = MINING.equals(kind) ? MINING : "tps";
        if (!config.getBoolean("features.discord-webhook.events." + event, true)) {
            return;
        }

        String specific = config.getString("features.discord-webhook.urls." + event, "");
        String global = config.getString("features.discord-webhook.url", "");
        String url = specific != null && !specific.isBlank() ? specific : global;
        if (url == null || url.isBlank() || url.equalsIgnoreCase("none") || url.contains("...")) {
            return;
        }

        String base = "features.discord-webhook.messages." + event + ".";
        String title = fill(config.getString(base + "title", "CraftersStaff"), playerName, values, serverName);
        String description = fill(config.getString(base + "description", ""), playerName, values, serverName);
        String content = fill(config.getString(base + "content", ""), playerName, values, serverName);
        boolean embed = config.getBoolean("features.discord-webhook.use-embed", true);
        int color = config.getInt("features.discord-webhook.embed-color", 0xFF0000);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                DiscordWebhook webhook = new DiscordWebhook(url);
                if (embed) {
                    webhook.addEmbed(new DiscordWebhook.EmbedObject()
                            .setTitle(title)
                            .setDescription(description)
                            .setColor(new Color(color)));
                } else {
                    webhook.setContent(content);
                }
                webhook.execute();
            } catch (IOException | RuntimeException failure) {
                ConsoleUtil.warn(plugin, "Failed to send the " + event + " webhook: " + failure.getMessage());
            }
        });
    }

    /** The raw template from {@code messages.yml}, or the caller's fallback when it is absent. */
    private String template(String key, String fallback) {
        FileConfiguration messages = plugin.getConfigManager().getConfig("messages");
        if (messages != null && messages.isSet(key)) {
            String raw = messages.getString(key);
            if (raw != null && !raw.isBlank()) {
                return raw;
            }
        }
        return fallback;
    }

    /**
     * Replaces the long placeholders the stock files use and the short ones older custom files
     * may still carry, so a configuration written for the previous build keeps working.
     */
    private static String fill(String template, String playerName, Map<String, String> values, String serverName) {
        String block = values.getOrDefault("block", "");
        String amount = values.getOrDefault("amount", "");
        String tps = values.getOrDefault("tps", "");

        return template
                .replace("%player_name%", playerName == null ? "" : playerName)
                .replace("%craftersstaff_block%", block)
                .replace("%craftersstaff_ore%", block)
                .replace("%block%", block)
                .replace("%craftersstaff_amount%", amount)
                .replace("%amount%", amount)
                .replace("%craftersstaff_tps%", tps)
                .replace("%tps%", tps)
                .replace("%craftersstaff_server%", serverName)
                .replace("%server%", serverName);
    }

    private String serverName() {
        String configured = plugin.getConfigManager().getConfig("config")
                .getString("settings.server-name", Bukkit.getServer().getName());
        return configured == null || configured.isBlank() ? Bukkit.getServer().getName() : configured;
    }
}
