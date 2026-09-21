package net.craftersdev.anticheat.bukkit.config;

import org.bukkit.ChatColor;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

public class Messages {

    private static final Map<String, String> MESSAGE_CACHE = new HashMap<>();
    private static Plugin plugin;

    public static void init(Plugin pl) {
        plugin = pl;
        reloadMessages();
    }

    public static void reloadMessages() {
        if (plugin == null) {
            return;
        }
        MESSAGE_CACHE.clear();
        File messagesFile = new File(plugin.getDataFolder(), "messages.yml");
        if (!messagesFile.exists()) {
            saveDefaultMessages(messagesFile);
        }
        FileConfiguration messages = YamlConfiguration.loadConfiguration(messagesFile);
        for (String key : messages.getKeys(true)) {
            if (messages.isString(key)) {
                MESSAGE_CACHE.put(key, color(messages.getString(key)));
            }
        }
    }

    private static void saveDefaultMessages(File file) {
        try (InputStream is = plugin.getResource("messages.yml")) {
            YamlConfiguration defaults;
            if (is != null) {
                defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(is, StandardCharsets.UTF_8));
            } else {
                defaults = generateDefaultMessages();
            }
            defaults.save(file);
        } catch (IOException e) {
            plugin.getLogger().warning("Failed to save default messages.yml: " + e.getMessage());
            YamlConfiguration fallback = generateDefaultMessages();
            try {
                fallback.save(file);
            } catch (IOException ignored) {
            }
        }
    }

    private static YamlConfiguration generateDefaultMessages() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("prefix", "&8[&eCraftersAntiCheat&8] &r");

        yaml.set("alerts.format", "&8[&eCAC&8] &c⚠ &7{player} &cflagged &f{check} &7[&e{category}&7] &c[{severity}&c] &8| &7Trust: &f{trust_score}&8/100 &7Ping: &f{ping}ms");
        yaml.set("alerts.toggled_on", "&aYou have enabled anti-cheat alerts.");
        yaml.set("alerts.toggled_off", "&cYou have disabled anti-cheat alerts.");
        yaml.set("alerts.console_notify", "&8[Staff] &c{player} &7-> &c{check} &7({category} {severity}) TS={trust_score}");

        yaml.set("cmd.no_permission", "&cYou do not have permission to run this command.");
        yaml.set("cmd.player_not_found", "&cPlayer not found.");
        yaml.set("cmd.usage", "&cCorrect usage: &f/{label} [alerts|reload|info <player>|reset <player>]");

        yaml.set("cmd.reload_done", "&aConfig, checks and messages reloaded successfully!");
        yaml.set("cmd.reload_failed", "&cReload failed. Check the console for details.");

        yaml.set("cmd.info.header", "&e&m---------&r &6Info for &f{player} &e&m---------");
        yaml.set("cmd.info.trust_score", "&7▸ Trust score: &f{trust_score}&8/100");
        yaml.set("cmd.info.status", "&7▸ Status: {status}");
        yaml.set("cmd.info.violations_total", "&7▸ Total violations: &f{violations_total}");
        yaml.set("cmd.info.last_flag", "&7▸ Last flag: &f{last_flag_check} &7(&e{last_flag_time}&7)");
        yaml.set("cmd.info.last_flag_none", "&7▸ Last flag: &aNone");
        yaml.set("cmd.info.footer", "&e&m------------------------------------");

        yaml.set("cmd.reset.success", "&aViolations and trust score for &f{player} &ahave been reset to 0/100.");
        yaml.set("cmd.reset.target_is_you", "&cYou cannot reset yourself with this command.");

        yaml.set("status.safe", "&aSafe");
        yaml.set("status.watch", "&eWatching");
        yaml.set("status.suspect", "&6Suspect");
        yaml.set("status.flagged", "&cFlagged");

        yaml.set("misc.plugin_enabled", "&aCraftersAntiCheat &fv{version} &ahas been enabled. Default mode: &eALERTS ONLY&a.");
        yaml.set("misc.plugin_disabled", "&cCraftersAntiCheat has been disabled.");
        yaml.set("misc.missing_protocollib", "&e[WARN] ProtocolLib is not present. Some packet-based checks will be disabled.");
        yaml.set("misc.missing_papi", "&7[INFO] PlaceholderAPI not detected. Placeholder expansion not registered.");
        yaml.set("misc.punishments_disabled", "&7[Punishments] The punishment system is DISABLED (config.yml -> punishments.enabled).");
        return yaml;
    }

    public static String get(String key) {
        String msg = MESSAGE_CACHE.getOrDefault(key, key);
        String prefix = MESSAGE_CACHE.getOrDefault("prefix", "");
        return msg.replace("{prefix}", prefix);
    }

    public static String format(String key, Object... replacements) {
        String msg = get(key);
        for (int i = 0; i < replacements.length - 1; i += 2) {
            String placeholder = String.valueOf(replacements[i]);
            String value = String.valueOf(replacements[i + 1]);
            msg = msg.replace(placeholder, value);
        }
        return msg;
    }

    public static String formatDetailsSummary(java.util.Map<String, Object> details) {
        if (details == null || details.isEmpty()) {
            return "No details";
        }
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        for (java.util.Map.Entry<String, Object> entry : details.entrySet()) {
            if (!first) {
                sb.append(", ");
            }
            sb.append(entry.getKey()).append("=").append(formatValue(entry.getValue()));
            first = false;
        }
        return sb.toString();
    }

    private static String formatValue(Object value) {
        if (value instanceof Double d) {
            return String.format("%.2f", d);
        }
        if (value instanceof Float f) {
            return String.format("%.2f", f);
        }
        return String.valueOf(value);
    }

    private static String color(String msg) {
        if (msg == null || msg.isEmpty()) {
            return msg;
        }
        StringBuilder out = new StringBuilder(msg.length());
        int i = 0;
        while (i < msg.length()) {
            char c = msg.charAt(i);
            if (c == '&' && i + 7 < msg.length() && msg.charAt(i + 1) == '#') {
                String hex = msg.substring(i + 2, i + 8);
                if (isValidHex(hex)) {
                    try {
                        net.md_5.bungee.api.ChatColor hexColor = net.md_5.bungee.api.ChatColor.of(java.awt.Color.decode("#" + hex));
                        out.append(hexColor);
                        i += 8;
                        continue;
                    } catch (Throwable ignored) {
                    }
                }
            }
            out.append(c);
            i++;
        }
        return ChatColor.translateAlternateColorCodes('&', out.toString());
    }

    private static boolean isValidHex(String s) {
        if (s == null || s.length() != 6) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            boolean ok = (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
            if (!ok) {
                return false;
            }
        }
        return true;
    }
}
