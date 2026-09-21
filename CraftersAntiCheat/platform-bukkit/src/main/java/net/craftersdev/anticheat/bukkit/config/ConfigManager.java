package net.craftersdev.anticheat.bukkit.config;

import net.craftersdev.anticheat.core.check.AbstractCheck;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public class ConfigManager {

    private final Plugin plugin;
    private FileConfiguration config;
    private FileConfiguration checksConfig;

    public ConfigManager(Plugin plugin) {
        this.plugin = plugin;
    }

    public void loadConfig() {
        plugin.saveDefaultConfig();
        plugin.reloadConfig();
        this.config = plugin.getConfig();
        loadChecksConfig();
    }

    public void reload() {
        plugin.reloadConfig();
        this.config = plugin.getConfig();
        loadChecksConfig();
        Messages.reloadMessages();
    }

    private void loadChecksConfig() {
        File checksFile = new File(plugin.getDataFolder(), "checks.yml");
        if (!checksFile.exists()) {
            saveDefaultChecks(checksFile);
        }
        this.checksConfig = YamlConfiguration.loadConfiguration(checksFile);
    }

    private void saveDefaultChecks(File checksFile) {
        try (InputStream is = plugin.getResource("checks.yml")) {
            if (is != null) {
                YamlConfiguration defaultChecks = YamlConfiguration.loadConfiguration(
                        new InputStreamReader(is, StandardCharsets.UTF_8)
                );
                defaultChecks.save(checksFile);
            } else {
                generateDefaultChecks(checksFile);
            }
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save default checks.yml: " + e.getMessage());
            generateDefaultChecks(checksFile);
        }
    }

    private void generateDefaultChecks(File checksFile) {
        YamlConfiguration yaml = new YamlConfiguration();
        String[] categories = {"MOVEMENT", "COMBAT", "PLAYER", "WORLD", "MISC"};
        String[][] checkNames = {
                {"Speed", "Fly", "NoFall"},
                {"KillAura", "Reach", "Aimbot"},
                {}, {}, {}
        };
        for (int i = 0; i < categories.length; i++) {
            for (String name : checkNames[i]) {
                String prefix = "checks." + categories[i] + "." + name + ".";
                yaml.set(prefix + "enabled", true);
                yaml.set(prefix + "threshold", 5.0);
                yaml.set(prefix + "decay", 0.5);
            }
        }
        try {
            yaml.save(checksFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Could not generate checks.yml: " + e.getMessage());
        }
    }

    public boolean isAlertsEnabled() {
        return config.getBoolean("alerts.enabled", true);
    }

    public int getAlertsAntiFloodSeconds() {
        return config.getInt("alerts.antiFloodSeconds", 3);
    }

    public String getAlertsPermission() {
        return config.getString("alerts.permission", "craftersanticheat.alerts");
    }

    public boolean isPunishmentsEnabled() {
        return config.getBoolean("punishments.enabled", false);
    }

    public String getLanguageFile() {
        return config.getString("language.file", "messages.yml");
    }

    public void loadCheckSettings(AbstractCheck check) {
        if (checksConfig == null) {
            return;
        }
        String category = check.getCategory().name();
        String name = check.getName();
        String path = "checks." + category + "." + name;
        ConfigurationSection section = checksConfig.getConfigurationSection(path);
        if (section == null) {
            return;
        }
        if (section.isSet("enabled")) {
            check.setEnabled(section.getBoolean("enabled"));
        }
        if (section.isSet("threshold")) {
            try {
                java.lang.reflect.Field thresholdField = AbstractCheck.class.getDeclaredField("threshold");
                thresholdField.setAccessible(true);
                thresholdField.setDouble(check, section.getDouble("threshold"));
            } catch (Exception ignored) {
            }
        }
        if (section.isSet("decay")) {
            try {
                java.lang.reflect.Field decayField = AbstractCheck.class.getDeclaredField("decayPerSecond");
                decayField.setAccessible(true);
                decayField.setDouble(check, section.getDouble("decay"));
            } catch (Exception ignored) {
            }
        }
    }

    public FileConfiguration getConfig() {
        return config;
    }

    public FileConfiguration getChecksConfig() {
        return checksConfig;
    }
}
