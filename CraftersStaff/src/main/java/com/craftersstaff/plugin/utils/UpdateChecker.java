package com.craftersstaff.plugin.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;

import java.net.URI;
import java.util.function.Consumer;
@SuppressWarnings("deprecation")

public class UpdateChecker {

    private final CraftersStaffPlugin plugin;


    public UpdateChecker(CraftersStaffPlugin plugin, int resourceId) {
        this.plugin = plugin;

    }

    private int parseVersionPart(String part) {
        String numeric = part.replaceAll("\\D", "");
        if (numeric.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(numeric);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private boolean isNewerVersion(String remote, String current) {
        String[] remoteParts = remote.split("\\.");
        String[] currentParts = current.split("\\.");
        int length = Math.max(remoteParts.length, currentParts.length);
        for (int i = 0; i < length; i++) {
            int r = i < remoteParts.length ? parseVersionPart(remoteParts[i]) : 0;
            int c = i < currentParts.length ? parseVersionPart(currentParts[i]) : 0;
            if (r > c) {
                return true;
            }
            if (r < c) {
                return false;
            }
        }
        return false;
    }

    public void getVersion(final Consumer<String> consumer) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                java.net.HttpURLConnection connection = (java.net.HttpURLConnection) URI.create("https://api.modrinth.com/v2/project/UAUjFHnX/version").toURL().openConnection();
                connection.setRequestMethod("GET");
                connection.setRequestProperty("User-Agent", "CraftersStaff-Plugin/2.0");
                
                if (connection.getResponseCode() == 200) {
                    try (java.io.InputStreamReader reader = new java.io.InputStreamReader(connection.getInputStream())) {
                        com.google.gson.JsonArray jsonArray = com.google.gson.JsonParser.parseReader(reader).getAsJsonArray();
                        if (!jsonArray.isEmpty()) {
                            com.google.gson.JsonObject latestVersion = jsonArray.get(0).getAsJsonObject();
                            consumer.accept(latestVersion.get("version_number").getAsString());
                        }
                    }
                }
            } catch (Exception exception) {
                com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Unable to check for updates: " + exception.getMessage());
            }
        });
    }
    
    public void checkForUpdates() {
        if (!plugin.getConfigManager().getConfig("config").getBoolean("features.update-checker.enabled", true)) {
            return;
        }

        getVersion(version -> {
            String currentVersion = plugin.getDescription().getVersion();
            if (!isNewerVersion(version, currentVersion)) {
                return;
            }
            String defaultMsg = "&8[&6CraftersStaff&8] &aNew update available! &7Current: &c%craftersstaff_current% &7New: &a%craftersstaff_new%\n&eDownload: &bhttps://modrinth.com/project/UAUjFHnX";
            String msg = plugin.getConfigManager().getMessage("general.update-available", defaultMsg)
                    .replace("%craftersstaff_current%", currentVersion)
                    .replace("%craftersstaff_new%", version);
            
            // Notify console
            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "New update available: &e" + version);
            
            // Notify admins
            if (plugin.getConfigManager().getConfig("config").getBoolean("features.update-checker.notify-admins", true)) {
                String finalMsg = ColorUtils.translate(msg);
                Bukkit.getOnlinePlayers().stream()
                        .filter(p -> p.hasPermission("craftersstaff.admin") || p.isOp())
                        .forEach(p -> p.sendMessage(finalMsg));
            }
        });
    }
}
