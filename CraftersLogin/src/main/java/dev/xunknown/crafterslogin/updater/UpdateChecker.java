package dev.xunknown.crafterslogin.updater;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.crafterslogin.CraftersLogin;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Checks Modrinth for the latest version of CraftersLogin and notifies online admins.
 * Uses project ID: 1ttKrKwS
 * Only adds missing keys to config — never overwrites user values.
 */
public class UpdateChecker implements Listener {

    private static final String MODRINTH_PROJECT_ID = "1ttKrKwS";
    private static final String MODRINTH_API_URL =
            "https://api.modrinth.com/v2/project/" + MODRINTH_PROJECT_ID + "/version";
    private static final String MODRINTH_PROJECT_URL =
            "https://modrinth.com/project/" + MODRINTH_PROJECT_ID;

    private final CraftersLogin plugin;
    private final AtomicReference<String> latestVersion = new AtomicReference<>(null);
    private final AtomicReference<String> latestVersionUrl = new AtomicReference<>(MODRINTH_PROJECT_URL);

    public UpdateChecker(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    /**
     * Starts the update checker. Checks immediately and then on the configured interval.
     */
    public void start() {
        if (!plugin.getConfig().getBoolean("updates.enable", true)) {
            return;
        }

        long intervalMinutes = plugin.getConfig().getLong("updates.check-interval", 60);
        long intervalTicks = 20L * 60L * intervalMinutes;

        // Run the first check after 3 seconds (60 ticks) to not block startup
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, this::checkForUpdate, 60L, intervalTicks);

        // Register join listener for admin notification
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /**
     * Performs a single version check against the Modrinth API.
     */
    public void checkForUpdate() {
        try {
            URL url = new URL(MODRINTH_API_URL + "?game_versions=[%221.21.5%22]&featured=true&loaders=[%22paper%22,%22purpur%22,%22velocity%22,%22bungeecord%22,%22waterfall%22]");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(6000);
            conn.setRequestMethod("GET");
            conn.setRequestProperty("User-Agent", "CraftersLogin/" + plugin.getDescription().getVersion() + " (Modrinth Update Checker)");
            conn.setRequestProperty("Accept", "application/json");

            String fetchedVersion = null;
            String fetchedUrl = null;

            if (conn.getResponseCode() == 200) {
                try (InputStreamReader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                    JsonArray versions = JsonParser.parseReader(reader).getAsJsonArray();
                    if (versions.size() > 0) {
                        JsonObject latest = versions.get(0).getAsJsonObject();
                        fetchedVersion = latest.get("version_number").getAsString();
                        // Build the direct version URL
                        String versionId = latest.get("id").getAsString();
                        fetchedUrl = MODRINTH_PROJECT_URL + "/version/" + versionId;
                    }
                }
            }

            // Fallback: query without game_version filter if featured/versioned query returned nothing
            if (fetchedVersion == null) {
                URL fallbackUrl = new URL(MODRINTH_API_URL);
                HttpURLConnection fallback = (HttpURLConnection) fallbackUrl.openConnection();
                fallback.setConnectTimeout(6000);
                fallback.setReadTimeout(6000);
                fallback.setRequestMethod("GET");
                fallback.setRequestProperty("User-Agent", "CraftersLogin/" + plugin.getDescription().getVersion());
                fallback.setRequestProperty("Accept", "application/json");

                if (fallback.getResponseCode() == 200) {
                    try (InputStreamReader reader = new InputStreamReader(fallback.getInputStream(), StandardCharsets.UTF_8)) {
                        JsonArray versions = JsonParser.parseReader(reader).getAsJsonArray();
                        if (versions.size() > 0) {
                            JsonObject latest = versions.get(0).getAsJsonObject();
                            fetchedVersion = latest.get("version_number").getAsString();
                            String versionId = latest.get("id").getAsString();
                            fetchedUrl = MODRINTH_PROJECT_URL + "/version/" + versionId;
                        }
                    }
                }
            }

            if (fetchedVersion != null) {
                String current = plugin.getDescription().getVersion();
                if (!fetchedVersion.equalsIgnoreCase(current) && isNewer(fetchedVersion, current)) {
                    latestVersion.set(fetchedVersion);
                    if (fetchedUrl != null) latestVersionUrl.set(fetchedUrl);
                    plugin.getLogger().info("[UpdateChecker] New version available: " + fetchedVersion
                            + " (current: " + current + ") → " + latestVersionUrl.get());

                    // Notify all online admins on main thread
                    final String finalVersion = fetchedVersion;
                    final String finalUrl = latestVersionUrl.get();
                    Bukkit.getScheduler().runTask(plugin, () ->
                            notifyAdmins(finalVersion, finalUrl));
                } else {
                    plugin.getLogger().fine("[UpdateChecker] Plugin is up to date (" + current + ").");
                }
            }

        } catch (Exception e) {
            plugin.getLogger().warning("[UpdateChecker] Could not contact Modrinth: " + e.getMessage());
        }
    }

    /**
     * Notifies online admins with a clickable update message.
     */
    @EventHandler
    public void onAdminJoin(PlayerJoinEvent event) {
        String latest = latestVersion.get();
        if (latest == null) return;

        Player player = event.getPlayer();
        if (!isNotifyTarget(player)) return;

        // Delay by 2 seconds so it appears after all join messages
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline()) sendUpdateNotification(player, latest, latestVersionUrl.get());
        }, 40L);
    }

    private void notifyAdmins(String version, String url) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (isNotifyTarget(player)) {
                sendUpdateNotification(player, version, url);
            }
        }
    }

    private boolean isNotifyTarget(Player player) {
        boolean notifyStaff = plugin.getConfig().getBoolean("updates.notify-staff", true);
        return notifyStaff && (player.isOp() || player.hasPermission("crafterslogin.admin"));
    }

    private void sendUpdateNotification(Player player, String version, String url) {
        String current = plugin.getDescription().getVersion();

        // Line 1: header
        player.sendMessage(plugin.getMessageManager().colorize(
                "&8&m                                        "));

        // Line 2: title
        player.sendMessage(plugin.getMessageManager().colorize(
                "  &b&lCraftersLogin &7— &eUpdate Available!"));

        // Line 3: versions
        player.sendMessage(plugin.getMessageManager().colorize(
                "  &7Current: &c" + current + "  &7→  &aLatest: &2" + version));

        // Line 4: clickable download button (uses Spigot's BungeeCord component API)
        TextComponent link = new TextComponent(
                plugin.getMessageManager().colorize("  &a&l[ Click here to download v" + version + " ]"));
        link.setClickEvent(new ClickEvent(ClickEvent.Action.OPEN_URL, url));
        link.setHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                new ComponentBuilder(plugin.getMessageManager().colorize(
                        "&7Click to open Modrinth\n&b" + url)).create()));
        player.spigot().sendMessage(link);

        // Line 5: footer
        player.sendMessage(plugin.getMessageManager().colorize(
                "&8&m                                        "));
    }

    /**
     * Compares two version strings (e.g. "2.1" vs "2.0") numerically.
     * Returns true if remote is newer than current.
     */
    private boolean isNewer(String remote, String current) {
        try {
            String[] r = remote.replaceAll("[^0-9.]", "").split("\\.");
            String[] c = current.replaceAll("[^0-9.]", "").split("\\.");
            int len = Math.max(r.length, c.length);
            for (int i = 0; i < len; i++) {
                int rv = i < r.length ? Integer.parseInt(r[i]) : 0;
                int cv = i < c.length ? Integer.parseInt(c[i]) : 0;
                if (rv > cv) return true;
                if (rv < cv) return false;
            }
        } catch (NumberFormatException ignored) {}
        // If we can't parse, treat as different version → show notification
        return !remote.equalsIgnoreCase(current);
    }

    /**
     * Returns the latest version found, or null if the plugin is up to date.
     */
    public String getLatestVersion() {
        return latestVersion.get();
    }
}
