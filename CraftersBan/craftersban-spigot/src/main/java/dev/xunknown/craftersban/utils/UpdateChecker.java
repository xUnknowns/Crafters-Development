package dev.xunknown.craftersban.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.craftersban.CraftersBan;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

public class UpdateChecker {

    public static final String PROJECT_ID = "89MtK2xN";
    public static final String UPDATE_PERMISSION = "craftersban.update.notify";
    private static final String PROJECT_BASE_URL = "https://modrinth.com/project/" + PROJECT_ID;

    private final CraftersBan plugin;
    private String currentVersion;
    private String latestVersion;
    private boolean updateAvailable;
    private String updateUrl = PROJECT_BASE_URL + "/versions";

    public UpdateChecker(CraftersBan plugin) {
        this.plugin = plugin;
        this.currentVersion = plugin.getPluginMeta().getVersion();
    }

    public static boolean canReceiveUpdateNotice(CommandSender sender) {
        if (sender == null) {
            return false;
        }
        return sender.isOp()
                || sender.hasPermission(UPDATE_PERMISSION)
                || sender.hasPermission("craftersban.admin");
    }

    public void checkForUpdates() {
        if (!plugin.getConfigManager().isUpdateCheckerEnabled()) {
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                URL url = new URL("https://api.modrinth.com/v2/project/" + PROJECT_ID + "/version");
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setRequestProperty(
                        "User-Agent", "CraftersBan/" + currentVersion + " (CraftersDevelopment)");

                if (connection.getResponseCode() == 200) {
                    try (InputStreamReader reader = new InputStreamReader(
                            connection.getInputStream(), StandardCharsets.UTF_8)) {
                        JsonArray jsonArray = JsonParser.parseReader(reader).getAsJsonArray();
                        if (!jsonArray.isEmpty()) {
                            JsonObject latestRelease = jsonArray.get(0).getAsJsonObject();
                            String versionNumber = latestRelease.has("version_number")
                                    ? latestRelease.get("version_number").getAsString()
                                    : "";
                            String versionId = latestRelease.has("id")
                                    ? latestRelease.get("id").getAsString()
                                    : versionNumber;

                            if (!versionNumber.isEmpty() && isNewerVersion(currentVersion, versionNumber)) {
                                this.latestVersion = versionNumber;
                                this.updateUrl = (versionId != null && !versionId.isBlank())
                                        ? PROJECT_BASE_URL + "/version/" + versionId
                                        : PROJECT_BASE_URL + "/versions";
                                this.updateAvailable = true;

                                Bukkit.getScheduler().runTask(plugin, this::notifyConsoleAndAuthorizedPlayers);
                            } else {
                                plugin.getLogger().info("CraftersBan is up to date (v" + currentVersion + ").");
                            }
                        }
                    }
                } else {
                    plugin.getLogger().warning(
                            "Failed to check for updates. Modrinth API returned code: "
                                    + connection.getResponseCode());
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to check for updates: " + e.getMessage());
            }
        });
    }

    private void notifyConsoleAndAuthorizedPlayers() {
        String current = currentVersion != null ? currentVersion : "";
        String latest = latestVersion != null ? latestVersion : "";
        String url = updateUrl != null ? updateUrl : (PROJECT_BASE_URL + "/versions");

        Bukkit.getConsoleSender().sendMessage(plugin.getMessageManager().getComponent(
                "updates.console",
                "%craftersban_current_version%", current,
                "%craftersban_new_version%", latest,
                "%craftersban_update_url%", url));

        if (!plugin.getConfigManager().isUpdateCheckerNotifyOnJoin()) {
            return;
        }
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (canReceiveUpdateNotice(online)) {
                plugin.getMessageManager().sendComponent(
                        online,
                        "updates.available",
                        "%craftersban_current_version%", current,
                        "%craftersban_new_version%", latest,
                        "%craftersban_update_url%", url);
            }
        }
    }

    public boolean isUpdateAvailable() {
        return updateAvailable;
    }

    private boolean isNewerVersion(String current, String remote) {
        String cleanCurrent = normalizeVersion(current);
        String cleanRemote = normalizeVersion(remote);
        try {
            String[] currentParts = cleanCurrent.split("\\.");
            String[] remoteParts = cleanRemote.split("\\.");
            int length = Math.max(currentParts.length, remoteParts.length);
            for (int i = 0; i < length; i++) {
                int currentPart = i < currentParts.length ? Integer.parseInt(currentParts[i]) : 0;
                int remotePart = i < remoteParts.length ? Integer.parseInt(remoteParts[i]) : 0;
                if (currentPart < remotePart) {
                    return true;
                }
                if (currentPart > remotePart) {
                    return false;
                }
            }
            return false;
        } catch (NumberFormatException e) {
            return !cleanCurrent.equalsIgnoreCase(cleanRemote);
        }
    }

    private static String normalizeVersion(String raw) {
        if (raw == null) {
            return "0";
        }
        String trimmed = raw.trim();
        if (trimmed.startsWith("v") || trimmed.startsWith("V")) {
            trimmed = trimmed.substring(1);
        }
        int dash = trimmed.indexOf('-');
        return dash > 0 ? trimmed.substring(0, dash) : trimmed;
    }

    public String getCurrentVersion() {
        return currentVersion;
    }

    public String getLatestVersion() {
        return latestVersion;
    }

    public String getUpdateUrl() {
        return updateUrl;
    }
}
