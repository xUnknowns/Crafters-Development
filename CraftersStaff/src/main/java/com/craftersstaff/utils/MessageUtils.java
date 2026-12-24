package com.craftersstaff.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.kyori.adventure.platform.bukkit.BukkitAudiences;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

/**
 * Utilidad para manejar mensajes del plugin.
 */
public final class MessageUtils {

    private static CraftersStaffPlugin plugin;
    private static BukkitAudiences audiences;
    private static final Map<String, String> messages = new HashMap<>();

    // Adventure Parsing Engine
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer SECTION_SERIALIZER = LegacyComponentSerializer.builder()
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .character('§')
            .build();
    private static final LegacyComponentSerializer AMPERSAND_HEX_SERIALIZER = LegacyComponentSerializer.builder()
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .character('&')
            .build();
    private static final Pattern BUNGEE_HEX_PATTERN = Pattern.compile(
            "(?i)&x&([0-9a-f])&([0-9a-f])&([0-9a-f])&([0-9a-f])&([0-9a-f])&([0-9a-f])");
    private static final Pattern AMP_HEX_PATTERN = Pattern.compile("(?i)&#([0-9a-f]{6})");
    private static final Pattern BRACE_HEX_PATTERN = Pattern.compile("(?i)\\{#([0-9a-f]{6})\\}");
    private static final Pattern LEGACY_CODE_PATTERN = Pattern.compile("(?i)&([0-9a-fklmnor])");

    private MessageUtils() {
    }

    /**
     * Inicializa el sistema de mensajes.
     */
    public static synchronized void initialize(CraftersStaffPlugin pluginInstance) {
        plugin = pluginInstance;
        if (audiences != null) {
            audiences.close();
        }
        audiences = BukkitAudiences.create(pluginInstance);
        reload();
    }

    public static synchronized void shutdown() {
        if (audiences != null) {
            audiences.close();
            audiences = null;
        }
    }

    public static void sendActionBar(org.bukkit.entity.Player player, String message) {
        if (player == null || !player.isOnline() || message == null) {
            return;
        }
        Component component = parseComponent(message);
        if (audiences != null) {
            audiences.player(player).sendActionBar(component);
        } else {
            player.sendMessage(SECTION_SERIALIZER.serialize(component));
        }
    }

    /**
     * Recarga los mensajes desde messages.yml.
     */
    public static synchronized void reload() {
        if (plugin == null) {
            return;
        }

        loadMessages();
    }

    private static void loadMessages() {
        messages.clear();
        String resourcePath = "lang/messages.yml";

        // Load from bundled resource
        try (InputStream resource = plugin.getResource(resourcePath)) {
            if (resource != null) {
                FileConfiguration bundledConfig = YamlConfiguration.loadConfiguration(
                    new InputStreamReader(resource, StandardCharsets.UTF_8)
                );
                loadFlatStringKeys(bundledConfig, messages);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Error loading bundled messages file: " + e.getMessage());
        }

        // Load from disk (overrides bundled)
        File langFile = new File(plugin.getDataFolder(), resourcePath);
        if (langFile.exists()) {
            FileConfiguration diskConfig = YamlConfiguration.loadConfiguration(langFile);
            loadFlatStringKeys(diskConfig, messages);
        }

        // Add default messages as fallback
        messages.putAll(getDefaultEnglishMessages());
    }

    private static void loadFlatStringKeys(FileConfiguration config, Map<String, String> targetMessages) {
        for (String key : config.getKeys(true)) {
            if (!config.isString(key)) {
                continue;
            }

            String value = config.getString(key);
            if (value != null) {
                targetMessages.put(key, value);
            }
        }
    }

    /**
     * Obtiene un mensaje.
     *
     * @param key clave del mensaje, por ejemplo "general.no-permission"
     * @param sender destinatario del mensaje
     * @return mensaje formateado con colores
     */
    public static String getMessage(String key, CommandSender sender) {
        String message = messages.get(key);

        if (message == null) {
            return "&c[Message not found: " + key + "]";
        }

        return formatColors(message);
    }

    /**
     * Obtiene un mensaje localizado con placeholders nombrados.
     */
    public static String getMessage(String key, CommandSender sender, Map<String, String> placeholders) {
        String message = getMessage(key, sender);

        if (placeholders == null || placeholders.isEmpty()) {
            return message;
        }

        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String value = entry.getValue() == null ? "" : entry.getValue();
            message = message.replace("{" + entry.getKey() + "}", value);
        }

        return message;
    }

    /**
     * Obtiene un mensaje localizado con parámetros posicionales.
     */
    public static String getMessage(String key, CommandSender sender, String... params) {
        String message = getMessage(key, sender);

        for (int i = 0; i < params.length; i++) {
            message = message.replace("{" + i + "}", params[i]);
        }

        return message;
    }

    public static Component parseComponent(String message) {
        if (message == null || message.isEmpty()) {
            return Component.empty();
        }
        String normalized = message.replace('\u00A7', '&');
        normalized = BUNGEE_HEX_PATTERN.matcher(normalized).replaceAll("<#$1$2$3$4$5$6>");
        normalized = AMP_HEX_PATTERN.matcher(normalized).replaceAll("<#$1>");
        normalized = BRACE_HEX_PATTERN.matcher(normalized).replaceAll("<#$1>");

        Matcher legacyMatcher = LEGACY_CODE_PATTERN.matcher(normalized);
        StringBuilder mini = new StringBuilder(normalized.length());
        while (legacyMatcher.find()) {
            String tag = legacyTagFor(Character.toLowerCase(legacyMatcher.group(1).charAt(0)));
            legacyMatcher.appendReplacement(mini, Matcher.quoteReplacement(tag));
        }
        legacyMatcher.appendTail(mini);

        try {
            return MINI_MESSAGE.deserialize(mini.toString());
        } catch (Exception ignored) {
            return AMPERSAND_HEX_SERIALIZER.deserialize(message.replace('\u00A7', '&'));
        }
    }

    public static String formatColors(String message) {
        if (message == null || message.isEmpty()) {
            return "";
        }
        try {
            return SECTION_SERIALIZER.serialize(parseComponent(message));
        } catch (Exception e) {
            return message.replace('\u00A7', '&').replace('&', '\u00A7');
        }
    }

    private static String legacyTagFor(char code) {
        return switch (code) {
            case '0' -> "<black>";
            case '1' -> "<dark_blue>";
            case '2' -> "<dark_green>";
            case '3' -> "<dark_aqua>";
            case '4' -> "<dark_red>";
            case '5' -> "<dark_purple>";
            case '6' -> "<gold>";
            case '7' -> "<gray>";
            case '8' -> "<dark_gray>";
            case '9' -> "<blue>";
            case 'a' -> "<green>";
            case 'b' -> "<aqua>";
            case 'c' -> "<red>";
            case 'd' -> "<light_purple>";
            case 'e' -> "<yellow>";
            case 'f' -> "<white>";
            case 'k' -> "<obfuscated>";
            case 'l' -> "<bold>";
            case 'm' -> "<strikethrough>";
            case 'n' -> "<underlined>";
            case 'o' -> "<italic>";
            case 'r' -> "<reset>";
            default -> "";
        };
    }
    
    public static String formatColors(org.bukkit.entity.Player player, String message) {
        if (message == null || message.isEmpty()) return "";
        if (player != null && org.bukkit.Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            message = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(player, message);
        }
        return formatColors(message);
    }

    private static Map<String, String> getDefaultEnglishMessages() {
        Map<String, String> messages = new HashMap<>();

        messages.put("general.no-permission", "\u00A7cYou do not have permission to use this command.");
        messages.put("general.player-not-found", "\u00A7cPlayer not found.");
        messages.put("general.self-action-error", "\u00A7cYou cannot perform this action on yourself.");
        messages.put("general.must-be-player", "\u00A7cThis command can only be executed by a player.");
        messages.put("general.cooldown", "\u00A7cYou must wait %craftersstaff_time% seconds before using this again.");
        messages.put("general.reload-success", "\u00A7aConfiguration reloaded successfully!");
        messages.put("general.reload-error", "\u00A7cError reloading configuration.");

        messages.put("stafflog.error.api-not-configured", "\u00A7c Cloudflare API URL is not configured. Contact an administrator.");
        messages.put("stafflog.error.integration-disabled", "\u00A7c Web integration is disabled in the configuration.");
        messages.put("stafflog.error.worker-not-found", "\u00A7c Could not find the web server. Verify the Worker is active.");
        messages.put("stafflog.error.connection-timeout", "\u00A7c Connection timeout. The server took too long to respond.");
        messages.put("stafflog.error.no-internet", "\u00A7c No internet connection. Check the server's connection.");
        messages.put("stafflog.error.forbidden", "\u00A7c Access denied. Check API credentials.");
        messages.put("stafflog.error.server-error", "\u00A7c Internal server error. Try again later.");
        messages.put("stafflog.error.unknown", "\u00A7c Unknown error. Contact an administrator.");

        messages.put("stafflog.error.unknown-subcommand", "\u00A7c Unknown subcommand. Use \u00A7f/stafflog help");
        messages.put("stafflog.sending-data", "\u00A7e Sending data to web editor...");
        messages.put("stafflog.success", "\u00A7a Data sent successfully. ID: \u00A7b%craftersstaff_id%");
        messages.put("stafflog.click-here", "\u00A7e\u00A7l[Click here to open panel]");

        messages.put("stafflog.apply.invalid-id", "\u00A7c Invalid ID. Must be a valid web editor ID.");
        messages.put("stafflog.apply.id-not-found", "\u00A7c No configuration found with this ID.");
        messages.put("stafflog.apply.applying", "\u00A7e Applying configuration from web editor...");
        messages.put("stafflog.apply.success", "\u00A7a Configuration applied successfully.");
        messages.put("stafflog.apply.error", "\u00A7c Error during configuration application.");

        messages.put("help.title", "Help");
        messages.put("help.available-commands", "Available commands");
        messages.put("help.description.main", "Open web editor");
        messages.put("help.description.apply", "Apply changes from editor");
        messages.put("help.description.reload", "Reload configuration");
        messages.put("help.description.help", "Show this help");
        messages.put("help.system-info", "Web Editor System");

        return messages;
    }
}
