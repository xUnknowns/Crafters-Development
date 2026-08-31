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

    public void register() {
        if (!plugin.getConfigManager().isLocalDatabase()) {
            plugin.getLogger().info("[Network] DB centralizada detectada. Bridge proxy desactivado.");
            return;
        }
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, NetworkPayload.CHANNEL);
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, NetworkPayload.CHANNEL, this);

        // â”€â”€ TCP client (optional) â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        String proxyHost = plugin.getConfigManager().getProxyTcpHost();
        int    proxyPort = plugin.getConfigManager().getProxyTcpPort();
        String secret    = plugin.getConfigManager().getProxyTcpSecret();
        if (proxyHost != null && !proxyHost.isBlank()) {
            tcpClient = new TcpProxyClient(plugin, proxyHost, proxyPort, secret);
            tcpClient.start();
        } else {
            plugin.getLogger().info("[Network] proxy-tcp-host not set â€“ using plugin messaging only.");
        }
    }

    public void unregister() {
        if (tcpClient != null) {
            tcpClient.stop();
            tcpClient = null;
        }
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
        plugin.getServer().getMessenger().unregisterIncomingPluginChannel(plugin, CHANNEL, this);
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

        NetworkPayload payload = NetworkCodec.fromBytes(message);
        if (payload == null || payload.getType() == null) {
            plugin.getLogger().warning("Ignored malformed network payload on " + CHANNEL + ".");
            return;
        }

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
        byte[] bytes = NetworkCodec.toBytes(payload);

        // â”€â”€ Try TCP first (works even with 0 players online) â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
        if (tcpClient != null && tcpClient.isConnected()) {
            if (tcpClient.enqueue(bytes)) {
                return; // TCP delivery confirmed â€“ skip plugin messaging
            }
        }

        // â”€â”€ Fallback: plugin messaging â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€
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

        // Invalidate the local Caffeine cache so next login check pulls from DB
        dev.xunknown.craftersban.core.repository.CachedPunishmentRepository cachedRepo =
            (dev.xunknown.craftersban.core.repository.CachedPunishmentRepository) plugin.getPunishmentRepository();
        if (punishment.getUuid() != null) {
            cachedRepo.invalidateLocalCache(punishment.getUuid().toString(), punishment.getType());
        }
        if (punishment.getIp() != null) {
            cachedRepo.invalidateLocalCache(punishment.getIp(), punishment.getType());
        }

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

        // Invalidate local cache
        dev.xunknown.craftersban.core.repository.CachedPunishmentRepository cachedRepo =
            (dev.xunknown.craftersban.core.repository.CachedPunishmentRepository) plugin.getPunishmentRepository();
        if (punishment.getUuid() != null) {
            cachedRepo.invalidateLocalCache(punishment.getUuid().toString(), punishment.getType());
        }
        if (punishment.getIp() != null) {
            cachedRepo.invalidateLocalCache(punishment.getIp(), punishment.getType());
        }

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
