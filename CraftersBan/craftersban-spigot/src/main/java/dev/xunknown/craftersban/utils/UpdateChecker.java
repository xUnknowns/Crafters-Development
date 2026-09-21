package dev.xunknown.craftersban.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.craftersban.CraftersBan;
import org.bukkit.Bukkit;

import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

public class UpdateChecker {

    private final CraftersBan plugin;
    private final String projectId = "89MtK2xN";
    private String latestVersion = null;
    private boolean updateAvailable = false;
    private final String updateUrl = "https://modrinth.com/plugin/craftersban/versions";

    public UpdateChecker(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @SuppressWarnings("deprecation")
    public void checkForUpdates() {
        if (!plugin.getConfigManager().isUpdateCheckerEnabled()) {
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                URL url = new URL("https://api.modrinth.com/v2/project/" + projectId + "/version");
                HttpURLConnection connection = (HttpURLConnection) url.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(5000);
                connection.setReadTimeout(5000);
                connection.setRequestProperty("User-Agent", "CraftersBan/" + plugin.getDescription().getVersion() + " (xUnknown)");

                if (connection.getResponseCode() == 200) {
                    try (InputStreamReader reader = new InputStreamReader(connection.getInputStream())) {
                        JsonArray jsonArray = JsonParser.parseReader(reader).getAsJsonArray();
                        if (jsonArray.size() > 0) {
                            JsonObject latestRelease = jsonArray.get(0).getAsJsonObject();
                            String versionNumber = latestRelease.get("version_number").getAsString();
                            String currentVersion = plugin.getDescription().getVersion();

                            if (isNewerVersion(currentVersion, versionNumber)) {
                                this.latestVersion = versionNumber;
                                this.updateAvailable = true;
                                
                                Bukkit.getConsoleSender().sendMessage(plugin.getMessageManager().getComponent("updates.available", 
                                        "%craftersban_new_version%", latestVersion, 
                                        "%craftersban_update_url%", updateUrl));
                            } else {
                                plugin.getLogger().info("CraftersBan is up to date (v" + currentVersion + ").");
                            }
                        }
                    }
                } else {
                    plugin.getLogger().warning("Failed to check for updates. Modrinth API returned code: " + connection.getResponseCode());
                }
            } catch (Exception e) {
                plugin.getLogger().warning("Failed to check for updates: " + e.getMessage());
            }
        });
    }

    public boolean isUpdateAvailable() {
        return updateAvailable;
    }

    private boolean isNewerVersion(String current, String remote) {
        try {
            String[] currentParts = current.split("\\.");
            String[] remoteParts = remote.split("\\.");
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
        } catch (NumberFormatException e) {
            // Fallback to simple check if non-numeric parts exist
            return !current.equalsIgnoreCase(remote);
        }
        return false;
    }

    public String getLatestVersion() {
        return latestVersion;
    }
    
    public String getUpdateUrl() {
        return updateUrl;
    }
}
