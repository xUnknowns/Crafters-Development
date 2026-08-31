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

                            // Simple version comparison (e.g. 2.9 != 3.0)
                            if (!currentVersion.equalsIgnoreCase(versionNumber)) {
                                this.latestVersion = versionNumber;
                                this.updateAvailable = true;
                                
                                String consoleMessage = plugin.getMessageManager().get("updates.available", 
                                        "%craftersban_new_version%", latestVersion, 
                                        "%craftersban_update_url%", updateUrl);
                                
                                Bukkit.getConsoleSender().sendMessage(plugin.getMessageManager().parseComponent(consoleMessage));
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

    public String getLatestVersion() {
        return latestVersion;
    }
    
    public String getUpdateUrl() {
        return updateUrl;
    }
}
