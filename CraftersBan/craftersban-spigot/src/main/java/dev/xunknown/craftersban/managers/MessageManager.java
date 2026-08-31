package dev.xunknown.craftersban.managers;

import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.utils.TimeFormatter;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

public class MessageManager {


    private final CraftersBan plugin;
    private FileConfiguration messagesConfig;

    @Inject
    public MessageManager(CraftersBan plugin) {
        this.plugin = plugin;
        load();
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "messages.yml");
        if (!file.exists()) {
            plugin.saveResource("messages.yml", false);
        }

        messagesConfig = YamlConfiguration.loadConfiguration(file);
        InputStream defaultStream = plugin.getResource("messages.yml");
        if (defaultStream != null) {
            YamlConfiguration defaultConfig =
                YamlConfiguration.loadConfiguration(new InputStreamReader(defaultStream));
            messagesConfig.setDefaults(defaultConfig);
        }

        messagesConfig.addDefault("geoip.timezone", "&7 Timezone  &fÂ» &e%craftersban_timezone%");
        messagesConfig.addDefault("geoip.footer", "&8&m----------------------------------------");
        messagesConfig.addDefault("lockdown.staff-notify-disabled", "&8[&cStaff&8] &e%craftersban_staff% &adeactivated lockdown on &e%craftersban_server%");
        messagesConfig.addDefault("errors.exempt-player", "&cThat player is exempt from punishments.");
        messagesConfig.addDefault("updates.available", "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_new_version%)</gray> <click:open_url:'%craftersban_update_url%'><green>[Download here]</green></click>");
    }

    /** @deprecated Use getKickScreenComponent for modern kick messages */
    @Deprecated
    public String getKickScreen(String type, Punishment punishment) {
        return LegacyComponentSerializer.legacySection().serialize(getKickScreenComponent(type, punishment));
    }

    public Component getKickScreenComponent(String type, Punishment punishment) {
        String raw = messagesConfig.getString(type + ".kick-screen", null);
        if (raw == null && type.endsWith(".temp")) {
            String baseType = type.substring(0, type.length() - 5);
            raw = messagesConfig.getString(baseType + ".temp-kick-screen", null);
        }

        if (raw == null) {
            raw = "<red>You have been punished.\n<gray>Reason: <yellow>%craftersban_reason%\n<gray>ID: <yellow>#%craftersban_id%";
        }

        if (punishment != null) {
            raw = replacePunishmentPlaceholders(raw, punishment);
        }

        raw = raw.replace("%craftersban_appeal_url%", plugin.getConfigManager().getAppealUrl());
        // Kick screens use MiniMessage (gradients, hover, click events, etc.)
        return parseMiniMessageComponent(raw);
    }

    public String get(String key, String... replacements) {
        String message = messagesConfig.getString(key);
        if (message == null) {
            plugin.getLogger().warning("Missing message key: " + key + " - using fallback.");
            message = getFallback(key);
        }

        for (int i = 0; i + 1 < replacements.length; i += 2) {
            message = message.replace(replacements[i], replacements[i + 1]);
        }

        message = message.replace("%craftersban_server%", plugin.getConfigManager().getServerName());
        message = message.replace("%craftersban_network%", plugin.getConfigManager().getNetworkName());

        if (shouldApplyPrefix(key)) {
            message = applyPrefix(message);
        }

        Component parsed = parseComponent(message);
        return LegacyComponentSerializer.legacySection().serialize(parsed);
    }

    public String getMessage(String key, String... replacements) {
        return get(key, replacements);
    }

    /**
     * Universal component parser for ALL plugin messages (chat, kick screens, console).
     * <p>
     * Supports: JSON components (Adventure Gson), MiniMessage tags, legacy {@code &} codes,
     * BBCode {@code [COLOR=...]}, hex {@code &#RRGGBB}, bare hex {@code <#RRGGBB>},
     * and section symbol {@code Â§} codes. All formats are normalized before parsing.
     */
    public Component parseComponent(String raw) {
        if (raw == null) return Component.empty();

        String trimmed = raw.trim();
        if (trimmed.startsWith("{") && trimmed.endsWith("}") && trimmed.contains("\"text\"")) {
            try {
                return GsonComponentSerializer.gson().deserialize(trimmed);
            } catch (Exception ignored) {
            }
        }

        return parseMiniMessageComponent(raw);
    }

    /**
     * Parses a MiniMessage string into an Adventure Component.
     * Now used globally for all plugin messages, safely handling legacy Â§ codes,
     * BBCode, and JSON configurations.
     */
    private Component parseMiniMessageComponent(String raw) {
        if (raw == null) return Component.empty();
        
        // Pre-process any & ampersand codes, BBCodes, and hex codes into MiniMessage tags
        String pre = raw.replace('\u00A7', '&')
            .replaceAll("\\[COLOR=([#A-Za-z0-9]+)\\]", "<color:$1>").replace("[/COLOR]", "</color>")
            .replaceAll("&#([0-9a-fA-F]{6})", "<color:#$1>")
            .replaceAll("<#([0-9a-fA-F]{6})>", "<color:#$1>")
            .replace("&0", "<black>").replace("&1", "<dark_blue>").replace("&2", "<dark_green>")
            .replace("&3", "<dark_aqua>").replace("&4", "<dark_red>").replace("&5", "<dark_purple>")
            .replace("&6", "<gold>").replace("&7", "<gray>").replace("&8", "<dark_gray>")
            .replace("&9", "<blue>").replace("&a", "<green>").replace("&b", "<aqua>")
            .replace("&c", "<red>").replace("&d", "<light_purple>").replace("&e", "<yellow>")
            .replace("&f", "<white>").replace("&l", "<bold>").replace("&o", "<italic>")
            .replace("&n", "<underlined>").replace("&m", "<strikethrough>").replace("&k", "<obfuscated>")
            .replace("&r", "<reset>");
        return MiniMessage.miniMessage().deserialize(pre);
    }

    public void reload() {
        load();
    }

    public void send(CommandSender sender, String key, String... replacements) {
        String message = get(key, replacements);
        for (String line : message.split("\n")) {
            sender.sendMessage(parseComponent(line));
        }
    }

    public String getMessage(String key) {
        return get(key);
    }

    private String getFallback(String key) {
        switch (key) {
            case "errors.no-permission":
                return "&cYou don't have permission to do that.";
            case "errors.player-not-found":
                return "&cPlayer not found: &e%craftersban_player%";
            case "errors.already-banned":
                return "&c%craftersban_player% is already banned.";
            case "errors.already-muted":
                return "&c%craftersban_player% is already muted.";
            case "errors.not-banned":
                return "&c%craftersban_player% is not banned.";
            case "errors.not-muted":
                return "&c%craftersban_player% is not muted.";
            case "errors.not-warned":
                return "&c%craftersban_player% has no active warnings.";
            case "errors.invalid-duration":
                return "&cInvalid duration format: &e%craftersban_duration%";
            case "errors.database-error":
                return "&cDatabase error. Check console.";
            case "errors.console-only":
                return "&cThis command can only be run from console.";
            case "errors.protected-player":
                return "&cYou cannot punish that player, they are protected.";
            case "errors.exempt-player":
                return "&cThat player is exempt from punishments.";
            case "geoip.timezone":
                return "&7 Timezone  &fÂ» &e%craftersban_timezone%";
            case "geoip.footer":
                return "&8&m----------------------------------------";
            case "lockdown.staff-notify-disabled":
                return "&8[&cStaff&8] &e%craftersban_staff% &adeactivated lockdown on &e%craftersban_server%";
            case "updates.available":
                return "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_new_version%)</gray> <click:open_url:'%craftersban_update_url%'><green>[Download here]</green></click>";
            default:
                return "&cAn error occurred. Check console for details.";
        }
    }

    private String replacePunishmentPlaceholders(String message, Punishment punishment) {
        String expires = punishment.isPermanent()
            ? messagesConfig.getString("duration.permanent", "Permanent")
            : TimeFormatter.formatDate(punishment.getEnd());

        String duration = punishment.isPermanent()
            ? messagesConfig.getString("duration.permanent-long", "Permanent")
            : TimeFormatter.formatDuration(punishment.getDuration());

        return message
            .replace("%craftersban_player%", punishment.getName() != null ? punishment.getName() : "N/A")
            .replace("%craftersban_player_uuid%", punishment.getUuid() != null ? punishment.getUuid().toString() : "N/A")
            .replace("%craftersban_staff%", punishment.getStaffName() != null ? punishment.getStaffName() : "CONSOLE")
            .replace("%craftersban_staff_uuid%", punishment.getStaffUuid() != null ? punishment.getStaffUuid().toString() : "N/A")
            .replace("%craftersban_id%", String.valueOf(punishment.getTypeId()))
            .replace("%craftersban_reason%", punishment.getReason() != null ? punishment.getReason() : "N/A")
            .replace("%craftersban_type%", punishment.getType() != null ? punishment.getType().name() : "N/A")
            .replace("%craftersban_duration%", duration)
            .replace("%craftersban_duration_raw%", punishment.getDuration() == -1L ? "perm" : punishment.getDuration() + "ms")
            .replace("%craftersban_expires%", expires)
            .replace("%craftersban_date%", TimeFormatter.formatDate(punishment.getStart()))
            .replace("%craftersban_time%", TimeFormatter.formatTime(punishment.getStart()))
            .replace("%craftersban_silent%", String.valueOf(punishment.isSilent()))
            .replace(
                "%craftersban_server%",
                punishment.getServer() != null
                    ? punishment.getServer()
                    : plugin.getConfigManager().getServerName()
            )
            .replace("%craftersban_network%", plugin.getConfigManager().getNetworkName())
            .replace("%craftersban_ip%", punishment.getIp() != null ? punishment.getIp() : "N/A");
    }

    private boolean shouldApplyPrefix(String key) {
        if (key == null || key.equals("prefix")) {
            return false;
        }
        // Never apply prefix to broadcast messages or kick screens
        if (key.contains(".broadcast") || key.contains("kick-screen")) {
            return false;
        }
        // Never apply prefix to warn messages (they have their own formatting)
        if (key.startsWith("warn.")) {
            return false;
        }
        // Never apply prefix to history display messages (headers, footers, entries)
        if (key.startsWith("history.")) {
            return false;
        }
        // Never apply prefix to list display messages
        if (key.startsWith("banlist.") || key.startsWith("mutelist.") || key.startsWith("warnlist.")) {
            return false;
        }
        // Never apply prefix to check/info display messages
        if (key.startsWith("checkban.") || key.startsWith("checkmute.") || key.startsWith("checkwarn.")) {
            return false;
        }
        // Never apply prefix to alts and geoip display messages
        if (key.startsWith("alts.") || key.startsWith("geoip.")) {
            return false;
        }
        // Never apply prefix to help messages (command descriptions)
        if (key.startsWith("help.")) {
            return false;
        }
        return true;
    }

    private String applyPrefix(String message) {
        String prefix = messagesConfig.getString("prefix", "");
        if (prefix.isEmpty()) {
            return message;
        }

        String[] lines = message.split("\n", -1);
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            if (!lines[i].isEmpty()) {
                builder.append(prefix).append("&f> &r").append(lines[i]);
            }
            if (i + 1 < lines.length) {
                builder.append('\n');
            }
        }
        return builder.toString();
    }
}
