package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.PluginInfo;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
public class ConfigManager {

    private final CraftersStaffPlugin plugin;
    private final Map<String, FileConfiguration> configs;
    private boolean configsUpdated;

    @Inject
    public ConfigManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.configs = new HashMap<>();
        loadConfigs();
        updateConfigs();
    }

    public void loadConfigs() {
        // Charger config.yml
        plugin.saveDefaultConfig();
        configs.put("config", plugin.getConfig());

        loadLanguage();
        loadItems();
        
        // Load menus
        loadMenus();
        loadCommandsConfig();
    }

    private void loadMenus() {
        File menuFolder = new File(plugin.getDataFolder(), "menus");
        if (!menuFolder.exists()) {
            menuFolder.mkdirs();
        }
        
        saveResourceIfNotExists("menus/staff_list.yml");
        saveResourceIfNotExists("menus/player_list.yml");
        saveResourceIfNotExists("menus/notes.yml");
        saveResourceIfNotExists("menus/staff_detail.yml");
        saveResourceIfNotExists("menus/reports.yml");

        configs.put("menus/staff_list", YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "menus/staff_list.yml")));
        configs.put("menus/player_list", YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "menus/player_list.yml")));
        configs.put("menus/notes", YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "menus/notes.yml")));
        configs.put("menus/staff_detail", YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "menus/staff_detail.yml")));
        configs.put("menus/reports", YamlConfiguration.loadConfiguration(new File(plugin.getDataFolder(), "menus/reports.yml")));
    }

    private void loadCommandsConfig() {
        File commandsFile = new File(plugin.getDataFolder(), "commands.yml");
        if (!commandsFile.exists()) {
            saveResourceIfNotExists("commands.yml");
        }
        configs.put("commands", YamlConfiguration.loadConfiguration(commandsFile));
    }

    private void loadLanguage() {
        saveResourceIfNotExists("messages.yml");

        File langFile = new File(plugin.getDataFolder(), "messages.yml");
        configs.put("messages", YamlConfiguration.loadConfiguration(langFile));
    }

    private void loadItems() {
        saveResourceIfNotExists("items.yml");
        File itemsFile = new File(plugin.getDataFolder(), "items.yml");
        configs.put("items", YamlConfiguration.loadConfiguration(itemsFile));
    }

    private void saveResourceIfNotExists(String resourcePath) {
        File file = new File(plugin.getDataFolder(), resourcePath);
        if (!file.exists()) {
            plugin.saveResource(resourcePath, false);
        }
    }
    
    public void updateConfigs() {
        configsUpdated = false;
        updateFileWithMerge("config.yml");
        updateFileWithMerge("messages.yml");
        updateFileWithMerge("items.yml");
        updateFileWithMerge("menus/staff_list.yml");
        updateFileWithMerge("menus/player_list.yml");
        updateFileWithMerge("menus/notes.yml");
        updateFileWithMerge("menus/staff_detail.yml");
        updateFileWithMerge("menus/reports.yml");
        updateFileWithMerge("commands.yml");
        if (configsUpdated) {
            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "Configuration files were updated to include new options without losing your changes.");
        }
    }
    
    private void updateFileWithMerge(String fileName) {
        File file = new File(plugin.getDataFolder(), fileName);
        if (!file.exists()) return;
        
        FileConfiguration fileConfig = YamlConfiguration.loadConfiguration(file);
        
        InputStream defConfigStream = plugin.getResource(fileName);
        if (defConfigStream == null) return;
        
        FileConfiguration defConfig = YamlConfiguration.loadConfiguration(
                new InputStreamReader(defConfigStream, StandardCharsets.UTF_8));

        // A menu whose on-disk layout predates the shipped one is replaced before the merge, so
        // the merge only has to add the keys the new layout brings.
        boolean refreshed = refreshLayout(fileName, file, fileConfig, defConfig);
        if (refreshed) {
            fileConfig = YamlConfiguration.loadConfiguration(file);
        }
        
        StringBuilder appended = new StringBuilder();
        boolean changed = false;
        
        for (String key : defConfig.getKeys(true)) {
            if (fileConfig.contains(key)) {
                continue;
            }
            
            Object defValue = defConfig.get(key);
            if (defValue == null) {
                continue;
            }
            
            fileConfig.set(key, defValue);
            
            YamlConfiguration single = new YamlConfiguration();
            single.set(key, defValue);
            String yaml = single.saveToString();
            
            if (appended.length() > 0 && !yaml.startsWith("\n")) {
                appended.append("\n");
            }
            appended.append(yaml.trim()).append("\n");
            changed = true;
        }
        
        if (changed && appended.length() > 0) {
            try (FileWriter writer = new FileWriter(file, StandardCharsets.UTF_8, true)) {
                writer.write("\n");
                writer.write("# ==========================================================================\n");
                writer.write("#  New options added by CraftersStaff " + PluginInfo.version(plugin) + "\n");
                writer.write("# --------------------------------------------------------------------------\n");
                writer.write("#  These keys were missing from your copy and took their default value.\n");
                writer.write("#  They work from here, but feel free to move them into the section they\n");
                writer.write("#  belong to above: the file is read as a whole, order does not matter.\n");
                writer.write("# ==========================================================================\n");
                writer.write(appended.toString());
            } catch (IOException e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Error merging/updating " + fileName + ": " + e.getMessage());
            }
        }

        if (changed || refreshed) {
            if (fileName.equals("config.yml")) {
                configs.put("config", fileConfig);
            } else if (fileName.equals("messages.yml")) {
                configs.put("messages", fileConfig);
            } else if (fileName.equals("items.yml")) {
                configs.put("items", fileConfig);
            } else {
                configs.put(fileName.replace(".yml", ""), fileConfig);
            }
            configsUpdated = true;
        }
    }

    /**
     * Replaces a menu file whose layout predates the shipped one.
     *
     * <p>The action bar moved to the left column and the close button to the bottom-right corner,
     * so an old file would keep upgraded servers on a layout the plugin no longer draws. The old
     * copy is kept next to the new one as {@code <name>.old.yml} rather than deleted.</p>
     *
     * @return {@code true} when the file was replaced and has to be read again
     */
    private boolean refreshLayout(String fileName, File file, FileConfiguration fileConfig, FileConfiguration defConfig) {
        if (!fileName.startsWith("menus/")) {
            return false;
        }

        int shipped = defConfig.getInt("layout-version", 0);
        if (shipped <= 0) {
            return false;
        }

        int installed = fileConfig.getInt("layout-version", 0);
        if (installed >= shipped) {
            return false;
        }

        File backup = new File(file.getParentFile(), file.getName().replace(".yml", "") + ".old.yml");
        try {
            java.nio.file.Files.move(file.toPath(), backup.toPath(),
                    java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            plugin.saveResource(fileName, true);
            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "The layout of " + fileName
                    + " changed (now " + shipped + "). A fresh copy was written and your old file is "
                    + backup.getName() + ".");
            return true;
        } catch (IOException | RuntimeException failed) {
            com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin,
                    "Could not refresh " + fileName + ": " + failed.getMessage());
            return false;
        }
    }

    public FileConfiguration getConfig(String name) {
        return configs.getOrDefault(name, plugin.getConfig());
    }

    public String getMessage(String path, String def) {
        FileConfiguration messages = configs.get("messages");
        if (messages != null && messages.contains(path)) {
            return getMessage(path);
        }
        return def == null ? "" : com.craftersstaff.utils.MessageUtils.formatColors(def);
    }

    public String getMessage(String path) {
        FileConfiguration messages = configs.get("messages");
        if (messages != null && messages.contains(path)) {
            String message = messages.getString(path);
            
            // Don't add prefix for items, formats, titles, menus, freeze or alert messages
            boolean noPrefix = path.startsWith("items.") || path.startsWith("menus.") 
                || path.startsWith("help.") || path.startsWith("freeze.")
                || path.startsWith("alerts.") || path.startsWith("network.")
                || path.startsWith("staff-chat.") || path.startsWith("reports.")
                || path.endsWith(".format") || path.endsWith(".name") || path.endsWith(".lore")
                // The update notice prints its own anchor on the line above; the clickable
                // button must not repeat the chat prefix.
                || path.equals("general.update-available-button");
            
            // Replace built-in plugin placeholders
            message = message.replace("%craftersstaff_version%", PluginInfo.version(plugin));
            
            // Format message first (MiniMessage tags), then prepend already-formatted prefix
            String formattedMessage = com.craftersstaff.utils.MessageUtils.formatColors(message);
            if (noPrefix) {
                return formattedMessage;
            }

            FileConfiguration configFile = configs.getOrDefault("config", plugin.getConfig());
            String rawPrefix = configFile.getString("settings.prefix", "&8[&6CraftersStaff&8]");
            String prefix = rawPrefix.isEmpty() ? "" : com.craftersstaff.utils.MessageUtils.formatColors(rawPrefix);
            return prefix.isEmpty() ? formattedMessage : prefix + " " + formattedMessage;
        }
        return "§c" + MISSING_MARKER + ": " + path;
    }

    /** Prefix of the text returned when a key does not exist. */
    public static final String MISSING_MARKER = "Message not found";

    /**
     * Tells a real message from the placeholder printed for an unknown key.
     *
     * <p>Every caller that falls back to a hardcoded default needs this test: the returned text is
     * colourised, so comparing it against the bare marker never matched.</p>
     */
    public static boolean isMissing(String message) {
        return message == null || message.contains(MISSING_MARKER);
    }

    /**
     * Get a message with player-specific placeholders replaced natively.
     * Replaces %player_name% with the player's name, and calls PlaceholderAPI if available.
     */
    public String getMessage(String path, org.bukkit.entity.Player player) {
        String message = getMessage(path);
        if (player != null) {
            message = message.replace("%player_name%", player.getName());
            if (org.bukkit.Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                message = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, message);
            }
        }
        return message;
    }

    public java.util.List<String> getMessageList(String path) {
        FileConfiguration messages = configs.get("messages");
        if (messages != null && messages.contains(path)) {
            java.util.List<String> list = messages.getStringList(path);
            java.util.List<String> coloredList = new java.util.ArrayList<>();
            for (String line : list) {
                coloredList.add(com.craftersstaff.utils.MessageUtils.formatColors(line));
            }
            return coloredList;
        }
        return new java.util.ArrayList<>();
    }

    public void reload() {
        plugin.reloadConfig();
        loadConfigs();
        updateConfigs();
    }
}
