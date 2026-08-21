package com.craftersstaff.proxy.shared;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.EnvironmentDetector;
import com.craftersstaff.plugin.utils.ConsoleUtil;


import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Manages network-wide messages that need to be distributed across the proxy network.
 * Messages containing %craftersstaff_server% variable are sent to the proxy for distribution.
 */
public class NetworkMessageManager {

    private final CraftersStaffPlugin plugin;
    private static final String CHANNEL = "craftersstaff:main";

    // Network message types
    public static final String NETWORK_STAFF_JOIN = "NETWORK_STAFF_JOIN";
    public static final String NETWORK_STAFF_LEAVE = "NETWORK_STAFF_LEAVE";
    public static final String NETWORK_VANISH_ENABLE = "NETWORK_VANISH_ENABLE";
    public static final String NETWORK_VANISH_DISABLE = "NETWORK_VANISH_DISABLE";
    public static final String NETWORK_FREEZE = "NETWORK_FREEZE";
    public static final String NETWORK_UNFREEZE = "NETWORK_UNFREEZE";
    public static final String NETWORK_REPORT = "NETWORK_REPORT";
    public static final String NETWORK_STAFF_CHAT = "NETWORK_STAFF_CHAT";

    public NetworkMessageManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Broadcast a network-wide message.
     * In proxy mode: sends to proxy for distribution
     * In standalone mode: broadcasts locally only
     */
    public void broadcastNetworkMessage(String messageType, Map<String, String> placeholders) {
        String serverName = plugin.getConfig().getString("settings.server-name", plugin.getServer().getName());
        placeholders.put("server", serverName);

        // Get message from config
        String message = getNetworkMessage(messageType, placeholders);
        if (message == null || message.isEmpty()) {
            return;
        }

        if (EnvironmentDetector.isProxyDetected() || EnvironmentDetector.getCurrentType().toString().contains("PROXY")) {
            // Send to proxy for network-wide distribution
            sendToProxy(messageType, placeholders, message);
        }

        // Always broadcast locally
        broadcastLocally(message);
    }

    /**
     * Send a network staff chat message
     */
    public void sendNetworkStaffChat(String player, String rankPrefix, String message) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", player);
        placeholders.put("rank_prefix", rankPrefix);
        placeholders.put("message", message);

        broadcastNetworkMessage(NETWORK_STAFF_CHAT, placeholders);
    }

    /**
     * Notify staff join across network
     */
    public void notifyStaffJoin(String playerName) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", playerName);
        broadcastNetworkMessage(NETWORK_STAFF_JOIN, placeholders);
    }

    /**
     * Notify staff leave across network
     */
    public void notifyStaffLeave(String playerName) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", playerName);
        broadcastNetworkMessage(NETWORK_STAFF_LEAVE, placeholders);
    }

    /**
     * Notify vanish enable across network
     */
    public void notifyVanishEnable(String playerName) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", playerName);
        broadcastNetworkMessage(NETWORK_VANISH_ENABLE, placeholders);
    }

    /**
     * Notify vanish disable across network
     */
    public void notifyVanishDisable(String playerName) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("player", playerName);
        broadcastNetworkMessage(NETWORK_VANISH_DISABLE, placeholders);
    }

    /**
     * Notify freeze across network
     */
    public void notifyFreeze(String staff, String target) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("staff", staff);
        placeholders.put("target", target);
        broadcastNetworkMessage(NETWORK_FREEZE, placeholders);
    }

    /**
     * Notify unfreeze across network
     */
    public void notifyUnfreeze(String staff, String target) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("staff", staff);
        placeholders.put("target", target);
        broadcastNetworkMessage(NETWORK_UNFREEZE, placeholders);
    }

    /**
     * Notify report across network
     */
    public void notifyReport(String reporter, String reported, String category) {
        Map<String, String> placeholders = new HashMap<>();
        placeholders.put("reporter", reporter);
        placeholders.put("reported", reported);
        placeholders.put("category", category);
        broadcastNetworkMessage(NETWORK_REPORT, placeholders);
    }

    /**
     * Send message to proxy for network distribution
     */
    private void sendToProxy(String messageType, Map<String, String> placeholders, String formattedMessage) {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {

            out.writeUTF("NETWORK_MESSAGE");
            out.writeUTF(messageType);
            out.writeUTF(formattedMessage);
            out.writeInt(placeholders.size());

            for (Map.Entry<String, String> entry : placeholders.entrySet()) {
                out.writeUTF(entry.getKey());
                out.writeUTF(entry.getValue());
            }

            // Send via plugin messaging
            if (!plugin.getServer().getOnlinePlayers().isEmpty()) {
                var player = plugin.getServer().getOnlinePlayers().iterator().next();
                player.sendPluginMessage(plugin, CHANNEL, byteOut.toByteArray());
            }

            if (plugin.getConfig().getBoolean("settings.debug", false)) {
                ConsoleUtil.debug(plugin, "[Network] Sent " + messageType + " to proxy");
            }

        } catch (IOException e) {
            if (plugin.getConfig().getBoolean("settings.debug", false)) {
                ConsoleUtil.debug(plugin, "[Network] Failed to send message to proxy: " + e.getMessage());
            }
        }
    }

    /**
     * Broadcast message locally to all staff
     */
    private void broadcastLocally(String message) {
        plugin.broadcastStaffMessage("craftersstaff.use", message, false);
    }

    /**
     * Get network message from config with placeholders replaced
     */
    private String getNetworkMessage(String messageType, Map<String, String> placeholders) {
        String configPath = "network." + messageType.toLowerCase().replace("network_", "").replace("_", "-") + ".message";

        // Handle special cases
        if (messageType.equals(NETWORK_STAFF_CHAT)) {
            configPath = "network.staff-chat.format";
        }

        String message = plugin.getConfig().getString(configPath);
        if (message == null) {
            // Fallback to default messages
            message = getDefaultMessage(messageType);
        }

        if (message == null) return null;

        // Replace placeholders
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            message = message.replace("{" + entry.getKey() + "}", entry.getValue());
        }

        return com.craftersstaff.plugin.utils.ColorUtils.translate(message);
    }

    /**
     * Default messages as fallback
     */
    private String getDefaultMessage(String messageType) {
        return switch (messageType) {
            case NETWORK_STAFF_JOIN -> "&8[&bNetwork&8] &a%craftersstaff_player% &7entered staff mode on &e%craftersstaff_server%";
            case NETWORK_STAFF_LEAVE -> "&8[&bNetwork&8] &c%craftersstaff_player% &7left staff mode on &e%craftersstaff_server%";
            case NETWORK_VANISH_ENABLE -> "&8[&bNetwork&8] &e%craftersstaff_player% &7is now invisible on &e%craftersstaff_server%";
            case NETWORK_VANISH_DISABLE -> "&8[&bNetwork&8] &e%craftersstaff_player% &7is no longer invisible on &e%craftersstaff_server%";
            case NETWORK_FREEZE -> "&8[&bNetwork&8] &b[Freeze] &8[&e%craftersstaff_server%&8] &f%craftersstaff_target% &7has been frozen by &f%craftersstaff_staff%";
            case NETWORK_UNFREEZE -> "&8[&bNetwork&8] &b[Freeze] &8[&e%craftersstaff_server%&8] &f%craftersstaff_target% &7has been unfrozen by &f%craftersstaff_staff%";
            case NETWORK_REPORT -> "&8[&bNetwork&8] &8[&6Report&8] &eNew report from &f%craftersstaff_reporter% &eagainst &c%craftersstaff_reported% &efor &6%craftersstaff_category% &7on &e%craftersstaff_server%";
            case NETWORK_STAFF_CHAT -> "&8[&bNetwork Staff&8] &8[&e%craftersstaff_server%&8] %craftersstaff_rank_prefix% &7%craftersstaff_player% &8: &f%craftersstaff_message%";
            default -> null;
        };
    }
}
