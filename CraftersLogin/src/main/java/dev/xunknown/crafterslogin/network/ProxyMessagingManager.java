package dev.xunknown.crafterslogin.network;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * ProxyMessagingManager — Dual-channel (Legacy + Modern) plugin messaging bridge.
 *
 * <p><b>Outbound (Backend → Proxy):</b>
 * <ul>
 *   <li>Sends AUTH_STATE packets after successful login.</li>
 *   <li>Sends SESSION_CLEAR packets when the player quits the backend.</li>
 * </ul>
 *
 * <p><b>Inbound (Proxy → Backend):</b>
 * <ul>
 *   <li>Receives SESSION_VALID packets from the proxy to skip re-authentication
 *       on sub-server switch.</li>
 * </ul>
 */
@Singleton
public class ProxyMessagingManager implements PluginMessageListener {

    private final CraftersLogin plugin;
    private final NetworkSessionManager networkSessionManager;

    // ── Modern namespaced channels ──────────────────────────────────────────
    public static final String CHANNEL_AUTH_STATE  = "crafterslogin:auth_state";
    public static final String CHANNEL_MAIN        = "crafterslogin:main";
    public static final String CHANNEL_VELOCITY    = "velocity:main";

    // ── Legacy channels (BungeeCord / Waterfall) ────────────────────────────
    public static final String CHANNEL_BUNGEE      = "BungeeCord";
    public static final String CHANNEL_BUNGEE_MAIN = "bungeecord:main";

    // ── Packet action identifiers ───────────────────────────────────────────
    private static final String ACTION_AUTH   = "AUTH_STATE";
    private static final String ACTION_CLEAR  = "SESSION_CLEAR";
    private static final String ACTION_VERIFY = "SESSION_VERIFY";
    private static final String ACTION_VALID  = "SESSION_VALID";

    @Inject
    public ProxyMessagingManager(CraftersLogin plugin, NetworkSessionManager networkSessionManager) {
        this.plugin = plugin;
        this.networkSessionManager = networkSessionManager;
    }

    // =========================================================================
    // Registration
    // =========================================================================

    public void registerChannels() {
        // Outgoing
        register(CHANNEL_AUTH_STATE, false);
        register(CHANNEL_MAIN, false);
        register(CHANNEL_VELOCITY, false);
        register(CHANNEL_BUNGEE, false);
        register(CHANNEL_BUNGEE_MAIN, false);

        // Incoming
        register(CHANNEL_AUTH_STATE, true);
        register(CHANNEL_MAIN, true);
        register(CHANNEL_VELOCITY, true);
        register(CHANNEL_BUNGEE, true);
        register(CHANNEL_BUNGEE_MAIN, true);

        plugin.getLogger().info("[Network] Plugin messaging channels registered (Legacy + Modern).");
    }

    private void register(String channel, boolean incoming) {
        if (incoming) {
            plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, channel, this);
        } else {
            plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, channel);
        }
    }

    // =========================================================================
    // Outbound Packets
    // =========================================================================

    /**
     * Notifies the proxy that this player is now fully authenticated.
     * Called by LoginCommand and RegisterCommand after successful auth.
     *
     * @param player The authenticated player.
     */
    public void sendAuthState(Player player) {
        if (!plugin.getProxyValidator().getProxyMode().requiresProxy()) return;
        if (!plugin.getConfig().getBoolean("network-sessions.enabled", true)) return;

        String ip = player.getAddress() != null
                ? player.getAddress().getAddress().getHostAddress()
                : "unknown";

        byte[] data = buildPacket(ACTION_AUTH, player.getUniqueId().toString(), ip);
        sendOnModernChannels(player, data);
        sendOnLegacyChannels(player, data);

        plugin.getLogger().fine("[Network] Sent AUTH_STATE for " + player.getName());
    }

    /**
     * Notifies the proxy to clear the session when the player disconnects from the backend.
     *
     * @param player The disconnecting player.
     */
    public void sendSessionClear(Player player) {
        if (!plugin.getProxyValidator().getProxyMode().requiresProxy()) return;
        if (!plugin.getConfig().getBoolean("network-sessions.enabled", true)) return;
        if (!plugin.getConfig().getBoolean("network-sessions.clear-session-on-proxy-quit", true)) return;

        byte[] data = buildPacket(ACTION_CLEAR, player.getUniqueId().toString());
        sendOnModernChannels(player, data);
        sendOnLegacyChannels(player, data);

        plugin.getLogger().fine("[Network] Sent SESSION_CLEAR for " + player.getName());
    }

    /**
     * Asks the proxy whether this player has an active network session.
     * The proxy responds with SESSION_VALID if the session is alive.
     *
     * @param player The player to verify.
     */
    public void requestSessionVerify(Player player) {
        if (!plugin.getProxyValidator().getProxyMode().requiresProxy()) return;
        if (!plugin.getConfig().getBoolean("network-sessions.remember-during-proxy-connection", true)) return;

        byte[] data = buildPacket(ACTION_VERIFY, player.getUniqueId().toString());
        sendOnModernChannels(player, data);
        sendOnLegacyChannels(player, data);
    }

    // =========================================================================
    // Inbound Packets
    // =========================================================================

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(message));
            String action = in.readUTF();

            switch (action) {
                case ACTION_VALID:
                    handleSessionValid(in, player);
                    break;
                case ACTION_CLEAR:
                    handleSessionClear(in);
                    break;
                default:
                    plugin.getLogger().fine("[Network] Unknown packet action '" + action + "' on channel " + channel);
            }
        } catch (IOException e) {
            plugin.getLogger().log(java.util.logging.Level.WARNING,
                    "[Network] Failed to parse plugin message on channel " + channel, e);
        }
    }

    // =========================================================================
    // Packet handlers
    // =========================================================================

    /**
     * Called when the proxy confirms a player's session is still valid.
     * We auto-authenticate the player without asking for a password again.
     */
    private void handleSessionValid(DataInputStream in, Player player) throws IOException {
        String uuidStr = in.readUTF();
        String ip      = in.readUTF();

        java.util.UUID uuid;
        try {
            uuid = java.util.UUID.fromString(uuidStr);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("[Network] Received SESSION_VALID with invalid UUID: " + uuidStr);
            return;
        }

        boolean sameIpOnly = plugin.getConfig().getBoolean("network-sessions.clear-session-on-proxy-quit", true);
        String storedIp = networkSessionManager.getAuthenticatedIp(uuid);

        boolean ipOk = !sameIpOnly
                || storedIp == null
                || storedIp.equals(ip);

        if (networkSessionManager.isAuthenticated(uuid) && ipOk) {
            // Auto-login on the main thread
            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                if (player.isOnline()) {
                    plugin.setAuthenticated(uuid, true);
                    networkSessionManager.refreshSession(uuid);
                    if (plugin.getSentinelBridge() != null) {
                        plugin.getSentinelBridge().emitAuthUpdate(player, true);
                    }
                    player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("network-session.restored"));
                    plugin.getLogger().info("[NetworkSession] Auto-login via network session for " + player.getName());

                    // Check staff security
                    org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                        try {
                            java.util.Optional<dev.xunknown.crafterslogin.models.PlayerAccount> accOpt = plugin.getDatabase().getAccountByUsername(player.getName());
                            accOpt.ifPresent(acc -> plugin.getStaffSecurityManager().checkStaffSecurity(player, acc, ip));
                        } catch (java.sql.SQLException e) {
                            plugin.getLogger().warning("Failed to fetch account for staff security check: " + e.getMessage());
                        }
                    });
                }
            });
        }
    }

    /**
     * Called when the proxy signals that a session must be cleared (player quit from network).
     */
    private void handleSessionClear(DataInputStream in) throws IOException {
        String uuidStr = in.readUTF();
        try {
            java.util.UUID uuid = java.util.UUID.fromString(uuidStr);
            networkSessionManager.invalidateSession(uuid);
        } catch (IllegalArgumentException e) {
            plugin.getLogger().warning("[Network] Received SESSION_CLEAR with invalid UUID: " + uuidStr);
        }
    }

    // =========================================================================
    // Packet helpers
    // =========================================================================

    private byte[] buildPacket(String action, String... fields) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(bytes);
            out.writeUTF(action);
            for (String field : fields) {
                out.writeUTF(field);
            }
            return bytes.toByteArray();
        } catch (IOException e) {
            plugin.getLogger().log(java.util.logging.Level.SEVERE, "[Network] Failed to build packet", e);
            return new byte[0];
        }
    }

    private void sendOnModernChannels(Player player, byte[] data) {
        if (data.length == 0) return;
        sendSafe(player, CHANNEL_AUTH_STATE, data);
        sendSafe(player, CHANNEL_MAIN, data);
    }

    private void sendOnLegacyChannels(Player player, byte[] data) {
        if (data.length == 0) return;
        sendSafe(player, CHANNEL_BUNGEE, data);
        sendSafe(player, CHANNEL_BUNGEE_MAIN, data);
    }

    private void sendSafe(Player player, String channel, byte[] data) {
        try {
            player.sendPluginMessage(plugin, channel, data);
        } catch (Exception e) {
            plugin.getLogger().fine("[Network] Could not send on channel " + channel + ": " + e.getMessage());
        }
    }
}
