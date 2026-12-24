package dev.xunknown.craftersban.network;

import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.LockdownManager;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.Collection;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;
import net.kyori.adventure.text.Component;

public class BackendNetworkBridge implements PluginMessageListener {
    /** Channel name â€” single source of truth is NetworkPayload.CHANNEL (craftersban-core). */
    static final String CHANNEL = NetworkPayload.CHANNEL;
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final CraftersBan plugin;
    private final ConcurrentLinkedQueue<byte[]> pendingMessages = new ConcurrentLinkedQueue<>();
    /** TCP client â€“ null when local DB is in use or not configured. */
    private TcpProxyClient tcpClient;

    @Inject
    public BackendNetworkBridge(CraftersBan plugin) {
        this.plugin = plugin;
    }

    private volatile boolean registered = false;

    public void register() {
        if (!plugin.getConfigManager().isLocalDatabase()) {
            plugin.getLogger().info("[Network] Centralized database active; legacy bridge listener disabled.");
            return;
        }
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, NetworkPayload.CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, NetworkPayload.CHANNEL, this);
        registered = true;

        // TCP client (2 startup attempts -> switch to STANDALONE if proxy does not answer)
        String proxyHost = plugin.getConfigManager().getProxyTcpHost();
        int    proxyPort = plugin.getConfigManager().getProxyTcpPort();
        String secret    = plugin.getConfigManager().getProxyTcpSecret();
        if (proxyHost != null && !proxyHost.isBlank()) {
            tcpClient = new TcpProxyClient(plugin, proxyHost, proxyPort, secret,
                () -> Bukkit.getScheduler().runTask(plugin, plugin::activateStandaloneMode));
            tcpClient.start();
        } else {
            plugin.getLogger().info("[Network] proxy-tcp-host not set – using plugin messaging fallback check.");
        }
    }

    public void unregister() {
        registered = false;
        pendingMessages.clear();
        if (tcpClient != null) {
            tcpClient.stop();
            tcpClient = null;
        }
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
    }

    public boolean isTcpConnected() {
        return tcpClient != null && tcpClient.isConnected();
    }

    public void sendPunishmentApplied(Punishment punishment, String broadcastMessage) {
        send(NetworkPayload.forPunishmentApplied(punishment, broadcastMessage));
    }

    public void sendPunishmentRemoved(
        Punishment punishment,
        String broadcastMessage,
        String removedByName,
        UUID removedByUuid
    ) {
        send(NetworkPayload.forPunishmentRemoved(punishment, broadcastMessage, removedByName, removedByUuid));
    }

    public void sendLockdownToggle(
        boolean enabled,
        String reason,
        String staffName,
        UUID staffUuid,
        String broadcastMessage
    ) {
        send(NetworkPayload.forLockdownToggle(localServerName(), enabled, reason, staffName, staffUuid, broadcastMessage));
    }

    public void flushPendingMessages(Player carrier) {
        if (carrier == null) {
            return;
        }

        byte[] next;
        while ((next = pendingMessages.poll()) != null) {
            carrier.sendPluginMessage(plugin, CHANNEL, next);
        }
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel)) {
            return;
        }

        NetworkCodec.DecodeOutcome outcome = NetworkCodec.decode(message, NetworkCodec.MAX_PLUGIN_MESSAGE_BYTES);
        if (!outcome.isValid()) {
            plugin.getLogger().warning("[Network] Rejected incoming payload on " + CHANNEL + ": " + outcome.errorReason());
            return;
        }
        NetworkPayload payload = outcome.payload();

        if (payload.getServer() != null && payload.getServer().equalsIgnoreCase(localServerName())) {
            return;
        }

        switch (payload.getType()) {
            case PUNISHMENT_APPLIED:
                handlePunishmentApplied(payload);
                break;
            case PUNISHMENT_REMOVED:
                handlePunishmentRemoved(payload);
                break;
            case LOCKDOWN_TOGGLE:
                handleLockdownToggle(payload);
                break;
            case SYNC_REQUEST:
            default:
                break;
        }
    }

    private void send(NetworkPayload payload) {
        if (!registered || plugin.getEnvironment() == dev.xunknown.craftersban.CraftersBan.Environment.BACKEND) {
            return;
        }
        byte[] bytes;
        try {
            bytes = NetworkCodec.toBytesChecked(payload, NetworkCodec.MAX_TCP_MESSAGE_BYTES);
        } catch (IllegalArgumentException invalid) {
            plugin.getLogger().warning("[Network] Cancelled invalid/oversized outbound payload: " + invalid.getMessage());
            return;
        }

        // Try TCP first (works even with 0 players online)
        if (tcpClient != null && tcpClient.isConnected()) {
            if (tcpClient.enqueue(bytes)) {
                return;
            }
        }

        if (bytes.length > NetworkCodec.MAX_PLUGIN_MESSAGE_BYTES) {
            plugin.getLogger().warning("[Network] Outbound plugin-messaging payload (" + bytes.length
                    + " bytes) exceeds limit (" + NetworkCodec.MAX_PLUGIN_MESSAGE_BYTES + " bytes); action dropped safely.");
            return;
        }

        // Fallback: plugin messaging
        Player carrier = firstOnlinePlayer();
        if (carrier == null) {
            pendingMessages.add(bytes);
            plugin.getLogger().warning(
                "[Network] No TCP connection and no online player available. " +
                "Message queued for delivery when a player joins.");
            return;
        }
        carrier.sendPluginMessage(plugin, CHANNEL, bytes);
    }

    private Player firstOnlinePlayer() {
        Collection<? extends Player> players = Bukkit.getOnlinePlayers();
        if (players.isEmpty()) {
            return null;
        }
        return players.iterator().next();
    }

    private void handlePunishmentApplied(NetworkPayload payload) {
        Punishment punishment = payload.toPunishment();
        if (punishment == null || punishment.getType() == null) {
            return;
        }

        // Refresh expired entries / trigger cache coherence cleanly via Rust store
        plugin.getPunishmentRepository().expireActivePunishments();

        switch (punishment.getType()) {
            case BAN:
                if (Boolean.TRUE.equals(payload.getKickNetworkWide())) {
                    kickPlayerIfOnline(punishment, punishment.isPermanent() ? "ban" : "ban.temp");
                }
                break;
            case IP_BAN:
                if (Boolean.TRUE.equals(payload.getKickNetworkWide())) {
                    kickPlayersByIp(punishment, punishment.isPermanent() ? "ipban" : "ipban.temp");
                }
                break;
            case MUTE:
            case IP_MUTE:
            case KICK:
            case WARN:
            default:
                break;
        }

        broadcastIfPresent(payload.getBroadcastMessage());
    }

    private void handlePunishmentRemoved(NetworkPayload payload) {
        Punishment punishment = payload.toPunishment();
        if (punishment == null || punishment.getType() == null) {
            return;
        }

        plugin.getPunishmentRepository().expireActivePunishments();

        broadcastIfPresent(payload.getBroadcastMessage());
    }

    private void handleLockdownToggle(NetworkPayload payload) {
        String localServerName = localServerName();
        LockdownManager lockdownManager = plugin.getLockdownManager();
        boolean enabled = Boolean.TRUE.equals(payload.getLockdownEnabled());

        if (enabled) {
            lockdownManager.lockServer(localServerName);
            lockdownManager.setLockdownReason(localServerName, Objects.toString(payload.getReason(), ""));
            lockdownManager.setLockdownStaff(localServerName, Objects.toString(payload.getStaff(), "CONSOLE"));
        } else {
            lockdownManager.unlockServer(localServerName);
        }

        broadcastIfPresent(payload.getBroadcastMessage());

        if (!enabled || !Boolean.TRUE.equals(payload.getKickNetworkWide())) {
            return;
        }

        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission("craftersban.lockdown.bypass")) {
                    continue;
                }

                dev.xunknown.craftersban.core.models.PunishmentImpl lockdownPunishment = new dev.xunknown.craftersban.core.models.PunishmentImpl();
                lockdownPunishment.setName(online.getName());
                lockdownPunishment.setUuid(online.getUniqueId());
                lockdownPunishment.setIp(online.getAddress() != null
                    ? online.getAddress().getAddress().getHostAddress()
                    : null);
                lockdownPunishment.setType(PunishmentType.KICK);
                lockdownPunishment.setReason(Objects.toString(payload.getReason(), "Maintenance"));
                lockdownPunishment.setStaffName(Objects.toString(payload.getStaff(), "CONSOLE"));
                lockdownPunishment.setStaffUuid(ZERO_UUID);
                lockdownPunishment.setServer(localServerName);
                lockdownPunishment.setDuration(-1L);
                lockdownPunishment.setStart(System.currentTimeMillis());
                lockdownPunishment.setEnd(-1L);
                lockdownPunishment.setActive(true);
                online.kick(plugin.getMessageManager().getKickScreenComponent("lockdown", lockdownPunishment));
            }
        });
    }

    private void broadcastIfPresent(String broadcastMsg) {
        if (broadcastMsg == null || broadcastMsg.isBlank()) {
            return;
        }
        Bukkit.broadcast(plugin.getMessageManager().parseComponent(broadcastMsg));
    }

    private void kickPlayerIfOnline(Punishment punishment, String screenType) {
        if (ZERO_UUID.equals(punishment.getUuid())) {
            return;
        }

        Player target = Bukkit.getPlayer(punishment.getUuid());
        if (target == null || !target.isOnline()) {
            return;
        }

        Component kickScreen = plugin.getMessageManager().getKickScreenComponent(screenType, punishment);
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (target.isOnline()) {
                target.kick(kickScreen);
            }
        });
    }

    private void kickPlayersByIp(Punishment punishment, String screenType) {
        if (punishment.getIp() == null || punishment.getIp().isBlank()) {
            return;
        }

        Component kickScreen = plugin.getMessageManager().getKickScreenComponent(screenType, punishment);
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getAddress() == null) {
                    continue;
                }
                String ip = online.getAddress().getAddress().getHostAddress();
                if (punishment.getIp().equals(ip)) {
                    online.kick(kickScreen);
                }
            }
        });
    }

    private String localServerName() {
        return plugin.getConfigManager().getServerName();
    }
}
