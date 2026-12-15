package dev.xunknown.craftersban.discord;

import com.google.gson.Gson;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Serialized Discord Bot configuration forwarded to CraftersGate's native Rust core.
 * Placeholders consistently use {@code %...%} syntax (for example {@code %online%}).
 */
public final class DiscordBotConfigData {

    private static final Gson GSON = new Gson();

    public boolean enabled;
    public String token;
    public String guildId;
    public String serverName;
    public String defaultReason;
    public long maxDurationMs;
    public String permanentLabel;
    public String activeLabel;
    public String inactiveLabel;
    public boolean resolveMojangFallback = true;
    public List<String> protectedPlayers = new ArrayList<>();
    public ProtectionConfig protection = new ProtectionConfig();
    public StatusConfig status = new StatusConfig();
    public Map<String, CommandConfig> commands = new LinkedHashMap<>();
    public Map<String, String> messages = new LinkedHashMap<>();

    public static final class ProtectionConfig {
        public boolean respectProtectedPlayers = true;
        public boolean protectOpAndPermission = true;
        public boolean allowDiscordAdminBypass = false;
        public List<String> bypassRoles = List.of();
    }

    public static final class StatusConfig {
        public boolean enabled = true;
        public String type = "WATCHING";
        public String text = "%online% players";
        public long updateIntervalSeconds = 60L;
    }

    public static final class CommandConfig {
        public boolean enabled;
        public String name;
        public String description;
        public List<String> allowedRoles = List.of();
        public List<String> allowedChannels = List.of();
        public boolean ephemeral;
    }

    public String toJson() {
        return GSON.toJson(this);
    }

    @SuppressWarnings("unchecked")
    public static DiscordBotConfigData fromMap(
            Map<?, ?> root,
            String serverName,
            String defaultReason,
            long maxDurationMs,
            String permanentLabel,
            String activeLabel,
            String inactiveLabel) {
        return fromMap(
                root,
                serverName,
                defaultReason,
                maxDurationMs,
                permanentLabel,
                activeLabel,
                inactiveLabel,
                List.of());
    }

    @SuppressWarnings("unchecked")
    public static DiscordBotConfigData fromMap(
            Map<?, ?> root,
            String serverName,
            String defaultReason,
            long maxDurationMs,
            String permanentLabel,
            String activeLabel,
            String inactiveLabel,
            List<String> extraProtectedPlayers) {
        DiscordBotConfigData data = new DiscordBotConfigData();
        data.serverName = nonNull(serverName, "Server");
        data.defaultReason = nonNull(defaultReason, "No reason specified");
        data.maxDurationMs = maxDurationMs;
        data.permanentLabel = nonNull(permanentLabel, "Permanent");
        data.activeLabel = nonNull(activeLabel, "ACTIVE");
        data.inactiveLabel = nonNull(inactiveLabel, "INACTIVE");
        if (extraProtectedPlayers != null) {
            for (String name : extraProtectedPlayers) {
                if (name != null && !name.isBlank()) {
                    data.protectedPlayers.add(name.trim());
                }
            }
        }

        if (root == null) {
            return data;
        }

        Map<?, ?> botMap = asMap(root.get("bot"));
        if (botMap != null) {
            data.enabled = asBoolean(botMap.get("enabled"), false);
            data.token = nonNull(asString(botMap.get("token"), ""), "");
            data.guildId = nonNull(asString(botMap.get("guild-id"), ""), "");
            data.resolveMojangFallback = asBoolean(botMap.get("resolve-mojang-fallback"), true);

            Map<?, ?> statusMap = asMap(botMap.get("status"));
            if (statusMap != null) {
                data.status.enabled = asBoolean(statusMap.get("enabled"), true);
                data.status.type = nonNull(asString(statusMap.get("type"), "WATCHING"), "WATCHING");
                data.status.text = nonNull(asString(statusMap.get("text"), "%online% players"), "%online% players");
                data.status.updateIntervalSeconds = asLong(statusMap.get("update-interval-seconds"), 60L);
            }
        }

        Map<?, ?> protMap = asMap(root.get("protection"));
        if (protMap != null) {
            data.protection.respectProtectedPlayers = asBoolean(protMap.get("respect-protected-players"), true);
            data.protection.protectOpAndPermission = asBoolean(protMap.get("protect-op-and-permission"), true);
            data.protection.allowDiscordAdminBypass = asBoolean(protMap.get("allow-discord-admin-bypass"), false);
            data.protection.bypassRoles = asStringList(protMap.get("bypass-roles"));
            for (String p : asStringList(protMap.get("protected-players"))) {
                if (!data.protectedPlayers.contains(p)) {
                    data.protectedPlayers.add(p);
                }
            }
        }

        Map<?, ?> commandsMap = asMap(root.get("commands"));
        if (commandsMap != null) {
            for (Map.Entry<?, ?> entry : commandsMap.entrySet()) {
                if (entry.getKey() == null) continue;
                Map<?, ?> cmdSection = asMap(entry.getValue());
                if (cmdSection == null) continue;
                CommandConfig cmd = new CommandConfig();
                String key = entry.getKey().toString().toLowerCase();
                cmd.enabled = asBoolean(cmdSection.get("enabled"), false);
                cmd.name = nonNull(asString(cmdSection.get("name"), key), key);
                cmd.description = nonNull(asString(cmdSection.get("description"), ""), "");
                cmd.allowedRoles = asStringList(cmdSection.get("allowed-roles"));
                cmd.allowedChannels = asStringList(cmdSection.get("allowed-channels"));
                cmd.ephemeral = asBoolean(cmdSection.get("ephemeral"), false);
                data.commands.put(key, cmd);
            }
        }

        Map<?, ?> messagesMap = asMap(root.get("messages"));
        if (messagesMap != null) {
            for (Map.Entry<?, ?> entry : messagesMap.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) continue;
                data.messages.put(entry.getKey().toString(), entry.getValue().toString());
            }
        }

        return data;
    }

    private static Map<?, ?> asMap(Object obj) {
        return obj instanceof Map<?, ?> map ? map : null;
    }

    private static String asString(Object obj, String fallback) {
        return obj == null ? fallback : obj.toString();
    }

    private static String nonNull(String candidate, String fallback) {
        return (candidate == null || candidate.isBlank()) ? fallback : candidate;
    }

    private static boolean asBoolean(Object obj, boolean fallback) {
        if (obj instanceof Boolean b) return b;
        if (obj instanceof String s) return Boolean.parseBoolean(s);
        return fallback;
    }

    private static long asLong(Object obj, long fallback) {
        if (obj instanceof Number n) return n.longValue();
        if (obj instanceof String s) {
            try {
                return Long.parseLong(s.trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static List<String> asStringList(Object obj) {
        if (!(obj instanceof List<?> raw)) {
            return List.of();
        }
        List<String> out = new ArrayList<>();
        for (Object item : raw) {
            if (item != null) {
                String text = item.toString().trim();
                if (!text.isEmpty()) {
                    out.add(text);
                }
            }
        }
        return out;
    }
}
