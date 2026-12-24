package dev.xunknown.craftersban.managers;

import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.utils.TimeFormatter;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;

public class MessageManager {
    private static final boolean HAS_MINIMESSAGE = checkMiniMessagePresent();
    private static final LegacyComponentSerializer LEGACY_HEX_SERIALIZER =
        LegacyComponentSerializer.builder().character('&').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final LegacyComponentSerializer SECTION_HEX_SERIALIZER =
        LegacyComponentSerializer.builder().character('§').hexColors().useUnusualXRepeatedCharacterHexFormat().build();
    private static final Pattern STRIP_LEGACY_COLOR_PATTERN =
        Pattern.compile("(?i)(?:\\u00A7x(?:\\u00A7[0-9a-f]){6}|\\u00A7[0-9a-fk-or])");

    private static boolean checkMiniMessagePresent() {
        try {
            Class.forName("net.kyori.adventure.text.minimessage.MiniMessage");
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Lazy bridge so Paper 1.16.5-1.18.1 servers without MiniMessage never fail class verification. */
    private static final class MiniMessageBridge {
        private static Component deserialize(String input) {
            return net.kyori.adventure.text.minimessage.MiniMessage.miniMessage().deserialize(input);
        }
    }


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

        try (InputStream mergeStream = plugin.getResource("messages.yml")) {
            if (mergeStream != null) {
                dev.xunknown.craftersban.config.YamlFileUpdater.UpdateResult result =
                    dev.xunknown.craftersban.config.YamlFileUpdater.mergeMissingKeys(
                        file.toPath(), mergeStream, java.util.Set.of(), null);
                for (String key : result.addedKeys()) {
                    plugin.getLogger().info("[MessageManager] Added missing message key '" + key + "' to messages.yml");
                }
            }
        } catch (java.io.IOException e) {
            plugin.getLogger().warning("[MessageManager] Could not update missing keys in messages.yml: " + e.getMessage());
        }

        messagesConfig = YamlConfiguration.loadConfiguration(file);
        InputStream defaultStream = plugin.getResource("messages.yml");
        if (defaultStream != null) {
            YamlConfiguration defaultConfig =
                YamlConfiguration.loadConfiguration(new InputStreamReader(defaultStream, StandardCharsets.UTF_8));
            messagesConfig.setDefaults(defaultConfig);
        }

        messagesConfig.addDefault("geoip.timezone", "&7 Timezone  &f» &e%craftersban_timezone%");
        messagesConfig.addDefault("geoip.footer", "&8&m----------------------------------------");
        messagesConfig.addDefault("lockdown.staff-notify-disabled", "&8[&cStaff&8] &e%craftersban_staff% &adeactivated lockdown on &e%craftersban_server%");
        messagesConfig.addDefault("errors.exempt-player", "&cThat player is exempt from punishments.");
        messagesConfig.addDefault("updates.available", "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_current_version% -> v%craftersban_new_version%)</gray>\n<gray>Download:</gray> <click:open_url:'%craftersban_update_url%'><aqua><underlined>%craftersban_update_url%</underlined></aqua></click>");
        messagesConfig.addDefault("updates.console", "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_current_version% -> v%craftersban_new_version%)</gray> <gray>Download:</gray> <aqua>%craftersban_update_url%</aqua>");
        messagesConfig.addDefault("history.revoked", "<color:#ffaa00>[REVOKED]</color>");
        messagesConfig.addDefault("history.expired", "<gray>[EXPIRED]</gray>");
        messagesConfig.addDefault("clearhistory.all-success", "<green>Deleted all punishment history</green> <dark_gray>(<white>%craftersban_count%</white> <gray>record(s) removed</gray>)</dark_gray><green>.</green>");
        messagesConfig.addDefault("clearhistory.id-success", "<green>Deleted sanction</green> <yellow>#%craftersban_id%</yellow> <dark_gray>(<white>%craftersban_type%</white> <gray>for</gray> <color:#ffaa00>%craftersban_player%</color>)</dark_gray><green>.</green>");
        messagesConfig.addDefault("clearhistory.player-success", "<green>Cleared punishment history for</green> <color:#ffaa00>%craftersban_player%</color> <dark_gray>(<white>%craftersban_count%</white> <gray>record(s) removed</gray>)</dark_gray><green>.</green>");
        messagesConfig.addDefault("clearhistory.id-not-found", "<red>No sanction record found with ID</red> <yellow>#%craftersban_id%</yellow><red>.</red>");
        messagesConfig.addDefault("clearhistory.empty", "<gray>There are no punishment history records to clear.</gray>");
        messagesConfig.addDefault("errors.usage-clearhistory", "<red>Usage:</red> <white>/clearhistory <all|id|player> [value]</white>");
        messagesConfig.addDefault("errors.invalid-sanction-id", "<red>Invalid sanction ID:</red> <yellow>%craftersban_id%</yellow>");
    }

    /** @deprecated Use getKickScreenComponent for modern kick messages */
    @Deprecated
    public String getKickScreen(String type, Punishment punishment) {
        return SECTION_HEX_SERIALIZER.serialize(getKickScreenComponent(type, punishment));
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
        if (message.contains("%craftersban_total_bans%")) {
            message = message.replace("%craftersban_total_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalBans()));
        }
        if (message.contains("%craftersban_total_active_bans%")) {
            message = message.replace("%craftersban_total_active_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalActiveBans()));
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
        if (message.contains("%craftersban_total_mutes%")) {
            message = message.replace("%craftersban_total_mutes%", String.valueOf(plugin.getPunishmentRepository().countTotalMutes()));
        }
        if (message.contains("%craftersban_total_warns%")) {
            message = message.replace("%craftersban_total_warns%", String.valueOf(plugin.getPunishmentRepository().countTotalWarns()));
        }
        if (message.contains("%craftersban_total_kicks%")) {
            message = message.replace("%craftersban_total_kicks%", String.valueOf(plugin.getPunishmentRepository().countTotalKicks()));
        }
        if (message.contains("%craftersban_total_unbans%")) {
            message = message.replace("%craftersban_total_unbans%", String.valueOf(plugin.getPunishmentRepository().countTotalUnbans()));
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

    /** Broadcasts a public server announcement if not silent and public broadcasts are enabled. */
    public void broadcastLocal(String key, boolean silent, String... replacements) {
        if (silent || !plugin.getConfigManager().isBroadcastPublic()) {
            return;
        }
        org.bukkit.Bukkit.broadcast(getComponent(key, replacements));
    }

    /** Builds a proxy-wide broadcast payload if not silent and public broadcasts are enabled. */
    public String buildProxyBroadcast(String key, boolean silent, String... replacements) {
        if (silent || !plugin.getConfigManager().isBroadcastPublic()) {
            return null;
        }
        return getRawString(key, replacements);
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
        return SECTION_HEX_SERIALIZER.serialize(getComponent(key, replacements));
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

    private static final Pattern BUNGEE_HEX_PATTERN =
        Pattern.compile("(?i)&x&([0-9a-f])&([0-9a-f])&([0-9a-f])&([0-9a-f])&([0-9a-f])&([0-9a-f])");
    private static final Pattern LEGACY_CODE_PATTERN =
        Pattern.compile("(?i)&([0-9a-fklmnor])");

    /**
     * Parses a MiniMessage string into an Adventure Component.
     * Supports MiniMessage tags/gradients, {@code <#RRGGBB>}, {@code &#RRGGBB},
     * {@code {#RRGGBB}}, Bungee/Spigot {@code &x&R&R&G&G&B&B}, BBCode {@code [COLOR=...]},
     * and case-insensitive legacy {@code &} or {@code §} codes.
     */
    private Component parseMiniMessageComponent(String raw) {
        if (raw == null || raw.isEmpty()) return Component.empty();

        String normalized = raw.replace('\u00A7', '&')
            .replaceAll("\\[COLOR=([#A-Za-z0-9]+)\\]", "<color:$1>")
            .replace("[/COLOR]", "</color>");

        normalized = BUNGEE_HEX_PATTERN.matcher(normalized).replaceAll("<#$1$2$3$4$5$6>");
        normalized = normalized
            .replaceAll("&#([0-9a-fA-F]{6})", "<#$1>")
            .replaceAll("\\{#([0-9a-fA-F]{6})\\}", "<#$1>");

        Matcher legacyMatcher = LEGACY_CODE_PATTERN.matcher(normalized);
        StringBuffer sb = new StringBuffer();
        while (legacyMatcher.find()) {
            String replacement = legacyTagFor(Character.toLowerCase(legacyMatcher.group(1).charAt(0)));
            legacyMatcher.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        legacyMatcher.appendTail(sb);

        if (HAS_MINIMESSAGE) {
            return MiniMessageBridge.deserialize(sb.toString());
        }
        return fallbackMiniMessageToComponent(sb.toString());
    }

    /** Extracts plain unformatted text safely across Adventure 4.0+ (Paper 1.16.5+). */
    public static String toPlainText(Component component) {
        if (component == null) {
            return "";
        }
        String serialized = LegacyComponentSerializer.legacySection().serialize(component);
        return STRIP_LEGACY_COLOR_PATTERN.matcher(serialized).replaceAll("");
    }

    private static Component fallbackMiniMessageToComponent(String input) {
        String s = input
            .replaceAll("(?i)<gradient:#([0-9a-f]{6})[^>]*>", "&#$1")
            .replaceAll("(?i)<color:#([0-9a-f]{6})>", "&#$1")
            .replaceAll("(?i)<#([0-9a-f]{6})>", "&#$1")
            .replaceAll("(?i)<black>", "&0")
            .replaceAll("(?i)<dark_blue>", "&1")
            .replaceAll("(?i)<dark_green>", "&2")
            .replaceAll("(?i)<dark_aqua>", "&3")
            .replaceAll("(?i)<dark_red>", "&4")
            .replaceAll("(?i)<dark_purple>", "&5")
            .replaceAll("(?i)<gold>", "&6")
            .replaceAll("(?i)<gray>", "&7")
            .replaceAll("(?i)<dark_gray>", "&8")
            .replaceAll("(?i)<blue>", "&9")
            .replaceAll("(?i)<green>", "&a")
            .replaceAll("(?i)<aqua>", "&b")
            .replaceAll("(?i)<red>", "&c")
            .replaceAll("(?i)<light_purple>", "&d")
            .replaceAll("(?i)<yellow>", "&e")
            .replaceAll("(?i)<white>", "&f")
            .replaceAll("(?i)<(?:bold|b)>", "&l")
            .replaceAll("(?i)<(?:italic|i)>", "&o")
            .replaceAll("(?i)<(?:underlined|u)>", "&n")
            .replaceAll("(?i)<(?:strikethrough|st)>", "&m")
            .replaceAll("(?i)<(?:obfuscated|obf)>", "&k")
            .replaceAll("(?i)<(?:reset|r)>", "&r")
            .replaceAll("(?i)<(?:newline|br)>", "\n")
            .replaceAll("(?i)</?(?:click|hover|gradient|rainbow|transition|color|reset|r|bold|b|italic|i|underlined|u|strikethrough|st|obfuscated|obf|black|dark_[a-z]+|gold|gray|blue|green|aqua|red|light_purple|yellow|white|#[0-9a-f]{6})(?:[:][^>]*)?>", "");
        return LEGACY_HEX_SERIALIZER.deserialize(s);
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
                return "<red>You do not have permission to do that.</red>";
            case "errors.usage-removewarn":
                return "<red>Usage:</red> <white>/removewarn <ID></white>";
            case "errors.usage-lastuuid":
                return "<red>Usage:</red> <white>/lastuuid <player></white>";
            case "errors.usage-sanctionlogs":
                return "<red>Usage:</red> <white>/sanctionlogs <player></white>";
            case "checkwarn.footer":
                return "<dark_gray><strikethrough>          </strikethrough></dark_gray> <gray>Page</gray> <white>%craftersban_page%</white><gray>/</gray><white>%craftersban_total_pages%</white> <dark_gray><strikethrough>          </strikethrough></dark_gray>";
            case "lastuuid.result":
                return "<gray>UUID of</gray> <white>%craftersban_player%</white><gray>:</gray> <yellow>%craftersban_uuid%</yellow>";
            case "lastuuid.not-found":
                return "<red>Could not find UUID for</red> <white>%craftersban_player%</white><red>.</red>";
            case "mutechat.enabled":
                return "<dark_gray>[<color:#ffaa00>CraftersBan</color>]</dark_gray> <red>Chat has been muted by</red> <color:#ffaa00>%craftersban_staff%</color><red>.</red>";
            case "mutechat.disabled":
                return "<dark_gray>[<color:#55ff55>CraftersBan</color>]</dark_gray> <green>Chat has been unmuted by</green> <color:#ffaa00>%craftersban_staff%</color><green>.</green>";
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
            case "errors.duration-too-long":
                return "<red>Duration exceeds the maximum allowed limit</red> <dark_gray>(max: <yellow>%craftersban_max_duration%</yellow>)</dark_gray><red>.</red>";
            case "duration.permanent":
            case "duration.permanent-long":
                return TimeFormatter.getPermanentLabel();
            case "updates.available":
                return "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_current_version% -> v%craftersban_new_version%)</gray>\n<gray>Download:</gray> <click:open_url:'%craftersban_update_url%'><aqua><underlined>%craftersban_update_url%</underlined></aqua></click>";
            case "updates.console":
                return "<yellow>A new version of CraftersBan is available!</yellow> <gray>(v%craftersban_current_version% -> v%craftersban_new_version%)</gray> <gray>Download:</gray> <aqua>%craftersban_update_url%</aqua>";
            case "history.revoked":
                return "<color:#ffaa00>[REVOKED]</color>";
            case "history.expired":
                return "<gray>[EXPIRED]</gray>";
            case "clearhistory.all-success":
                return "<green>Deleted all punishment history</green> <dark_gray>(<white>%craftersban_count%</white> <gray>record(s) removed</gray>)</dark_gray><green>.</green>";
            case "clearhistory.id-success":
                return "<green>Deleted sanction</green> <yellow>#%craftersban_id%</yellow> <dark_gray>(<white>%craftersban_type%</white> <gray>for</gray> <color:#ffaa00>%craftersban_player%</color>)</dark_gray><green>.</green>";
            case "clearhistory.player-success":
                return "<green>Cleared punishment history for</green> <color:#ffaa00>%craftersban_player%</color> <dark_gray>(<white>%craftersban_count%</white> <gray>record(s) removed</gray>)</dark_gray><green>.</green>";
            case "clearhistory.id-not-found":
                return "<red>No sanction record found with ID</red> <yellow>#%craftersban_id%</yellow><red>.</red>";
            case "clearhistory.empty":
                return "<gray>There are no punishment history records to clear.</gray>";
            case "errors.usage-clearhistory":
                return "<red>Usage:</red> <white>/clearhistory <all|id|player> [value]</white>";
            case "errors.invalid-sanction-id":
                return "<red>Invalid sanction ID:</red> <yellow>%craftersban_id%</yellow>";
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
            .replace("%craftersban_total_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalBans()))
            .replace("%craftersban_total_active_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalActiveBans()))
            .replace("%craftersban_total_permanent_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalPermanentBans()))
            .replace("%craftersban_total_temporary_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalTemporaryBans()))
            .replace("%craftersban_total_ip_bans%", String.valueOf(plugin.getPunishmentRepository().countTotalIpBans()));
    }

    private boolean shouldApplyPrefix(String key) {
        if (key == null || key.equals("prefix")) {
            return false;
        }
        // Never apply prefix to broadcast messages or kick screens
        if (key.contains(".broadcast") || key.contains(".proxy-broadcast") || key.contains("kick-screen")) {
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
