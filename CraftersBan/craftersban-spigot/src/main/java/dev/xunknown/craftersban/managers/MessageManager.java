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

    /**
     * Returns the raw string with all placeholders replaced, but NOT parsed into a Component.
     * Useful for sending messages over Redis that will be parsed by other servers.
     */
    public String getRawString(String key, String... replacements) {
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

        if (message.contains("%craftersban_total_sanctions%")) {
            message = message.replace("%craftersban_total_sanctions%", String.valueOf(plugin.getPunishmentRepository().countTotalPunishments()));
        }
        if (message.contains("%craftersban_total_permanent_bans%")) {
            message = message.replace("%craftersban_total_permanent_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalPermanentBans()));
        }
        if (message.contains("%craftersban_total_temporary_bans%")) {
            message = message.replace("%craftersban_total_temporary_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalTemporaryBans()));
        }
        if (message.contains("%craftersban_total_ip_bans%")) {
            message = message.replace("%craftersban_total_ip_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalIpBans()));
        }

        if (shouldApplyPrefix(key)) {
            String prefix = messagesConfig.getString("prefix", "");
            message = prefix + "<dark_gray> \u00bb </dark_gray>" + message;
        }

        return message;
    }

    /**
     * Returns the message as a fully-parsed Adventure {@link Component}.
     * This is the canonical method — all other send paths should use this.
     * It never goes through legacy serialization, so gradients and hex colors
     * work correctly in every context.
     */
    public Component getComponent(String key, String... replacements) {
        return parseComponent(getRawString(key, replacements));
    }

    /**
     * Sends a message directly as a Component — use this instead of
     * {@code sender.sendMessage(get(...))} to preserve colors and gradients.
     */
    public void sendComponent(CommandSender sender, String key, String... replacements) {
        sender.sendMessage(getComponent(key, replacements));
    }

    /**
     * Returns the message as a legacy-serialized string (for APIs that require strings).
     * Internally uses {@link #getComponent(String, String...)} — no double-serialization.
     *
     * @deprecated Prefer {@link #sendComponent(CommandSender, String, String...)} or
     *             {@link #getComponent(String, String...)} for proper color support.
     */
    public String get(String key, String... replacements) {
        return LegacyComponentSerializer.legacySection().serialize(getComponent(key, replacements));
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
                return "<red>You don't have permission to do that.</red>";
            case "errors.player-not-found":
                return "<red>Player not found:</red> <yellow>%craftersban_player%</yellow>";
            case "errors.already-banned":
                return "<color:#ff5555>%craftersban_player%</color> <red>is already banned.</red>";
            case "errors.already-muted":
                return "<color:#ffaa00>%craftersban_player%</color> <red>is already muted.</red>";
            case "errors.not-banned":
                return "<color:#ff5555>%craftersban_player%</color> <red>is not banned.</red>";
            case "errors.not-muted":
                return "<color:#ffaa00>%craftersban_player%</color> <red>is not muted.</red>";
            case "errors.not-warned":
                return "<color:#ffff55>%craftersban_player%</color> <red>has no active warnings.</red>";
            case "errors.invalid-duration":
                return "<red>Invalid duration format:</red> <yellow>%craftersban_duration%</yellow>";
            case "errors.database-error":
                return "<red>Database error. Check console.</red>";
            case "errors.console-only":
                return "<red>This command can only be run from console.</red>";
            case "errors.protected-player":
                return "<red>You cannot punish that player, they are protected.</red>";
            case "errors.exempt-player":
                return "<red>That player is exempt from punishments.</red>";
            case "errors.cannot-punish-self":
                return "<red>You cannot punish yourself.</red>";
            case "errors.usage-ban":
                return "<red>Usage:</red> <white>/ban [-s] <player> [duration] [reason]</white>";
            case "errors.usage-ipban":
                return "<red>Usage:</red> <white>/ipban [-s] <player|IP> [duration] [reason]</white>";
            case "errors.usage-mute":
                return "<red>Usage:</red> <white>/mute [-s] <player> [duration] [reason]</white>";
            case "errors.usage-ipmute":
                return "<red>Usage:</red> <white>/ipmute [-s] <player|IP> [duration] [reason]</white>";
            case "errors.usage-kick":
                return "<red>Usage:</red> <white>/kick [-s] <player> [reason]</white>";
            case "errors.usage-warn":
                return "<red>Usage:</red> <white>/warn [-s] <player> [reason]</white>";
            case "errors.usage-tempwarn":
                return "<red>Usage:</red> <white>/tempwarn [-s] <player> <duration> [reason]</white>";
            case "errors.usage-unban":
                return "<red>Usage:</red> <white>/unban <player|IP></white>";
            case "errors.usage-unmute":
                return "<red>Usage:</red> <white>/unmute <player|IP></white>";
            case "errors.usage-unwarn":
                return "<red>Usage:</red> <white>/unwarn <player> [ID]</white>";
            case "errors.usage-history":
                return "<red>Usage:</red> <white>/history <player> [page]</white>";
            case "errors.usage-banlist":
                return "<red>Usage:</red> <white>/banlist [page]</white>";
            case "errors.usage-mutelist":
                return "<red>Usage:</red> <white>/mutelist [page]</white>";
            case "errors.usage-checkban":
                return "<red>Usage:</red> <white>/checkban <player|IP></white>";
            case "errors.usage-checkmute":
                return "<red>Usage:</red> <white>/checkmute <player></white>";
            case "errors.usage-checkwarn":
                return "<red>Usage:</red> <white>/checkwarn <player></white>";
            case "errors.usage-alts":
                return "<red>Usage:</red> <white>/alts <player></white>";
            case "errors.usage-geoip":
                return "<red>Usage:</red> <white>/geoip <player></white>";
            case "errors.usage-shadowban":
                return "<red>Usage:</red> <white>/shadowban <player></white>";
            case "errors.usage-lockdown":
                return "<red>Usage:</red> <white>/lockdown [reason] [server:<name>|*]</white>";
            case "errors.usage-rollback":
                return "<red>Usage:</red> <white>/rollback <staff> <duration></white>";
            case "errors.invalid-page":
                return "<red>Page must be a valid number.</red>";
            case "errors.ip-not-found":
                return "<red>No IP address found for</red> <yellow>%craftersban_player%</yellow><red>.</red>";
            case "errors.geoip-disabled":
                return "<red>GeoIP lookup is not enabled on this server.</red>";
            case "geoip.timezone":
                return "<gray> Timezone  » <yellow>%craftersban_timezone%</yellow></gray>";
            case "geoip.footer":
                return "<dark_gray>----------------------------------------</dark_gray>";
            case "lockdown.staff-notify-disabled":
                return "<dark_gray>[<red>Staff</red>]</dark_gray> <yellow>%craftersban_staff%</yellow> <green>deactivated lockdown on</green> <yellow>%craftersban_server%</yellow>";
            case "updates.available":
                return "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_new_version%)</gray> <click:open_url:'%craftersban_update_url%'><green>[Download here]</green></click>";
            default:
                return "<red>An error occurred. Check console for details.</red>";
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
            .replace("%craftersban_ip%", punishment.getIp() != null ? punishment.getIp() : "N/A")
            .replace("%craftersban_total_sanctions%", String.valueOf(plugin.getPunishmentRepository().countTotalPunishments()))
            .replace("%craftersban_total_permanent_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalPermanentBans()))
            .replace("%craftersban_total_temporary_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalTemporaryBans()))
            .replace("%craftersban_total_ip_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalIpBans()));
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


}
