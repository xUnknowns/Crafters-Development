package dev.xunknown.craftersban.proxy.bungee;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.network.NetworkCodec;
import dev.xunknown.craftersban.network.NetworkPayload;
import dev.xunknown.craftersban.proxy.ProxyCoordinator;
import dev.xunknown.craftersban.proxy.ProxyKickResult;
import dev.xunknown.craftersban.proxy.ProxyLogger;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Collection;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.event.PostLoginEvent;
import net.md_5.bungee.api.event.ServerConnectEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.scheduler.ScheduledTask;
import net.md_5.bungee.event.EventHandler;

/**
 * BungeeCord / Waterfall bootstrap for CraftersBan proxy mode.
 *
 * <p>Compatible with BungeeCord 1.8 through latest and Waterfall (any version).
 * Uses the legacy {@code net.md_5.bungee} API surface which is identical across
 * all BungeeCord-family proxies.
 *
 * <h3>Two notification channels</h3>
 * <ol>
 *   <li><b>Plugin messaging</b> – classic channel {@code craftersban:network}.
 *       Requires at least one player on the backend to carry the message.</li>
 *   <li><b>Internal TCP</b> – {@link dev.xunknown.craftersban.proxy.ProxyTcpServer}
 *       opened by {@link ProxyCoordinator}. Works even with zero players online.</li>
 * </ol>
 */
public class CraftersBanBungeeBootstrap extends Plugin implements Listener {
    private ProxyCoordinator coordinator;
    private ScheduledTask telemetryTask;
    private ScheduledTask discordBotTask;
    private final java.util.concurrent.atomic.AtomicInteger discordStatTick = new java.util.concurrent.atomic.AtomicInteger();

    @Override
    public void onEnable() {
        Plugin gatePlugin = getProxy().getPluginManager().getPlugin("CraftersGate");
        if (gatePlugin == null) {
            getLogger().severe("[CraftersBan] CraftersGate is required on BungeeCord/Waterfall to run CraftersBan.");
            return;
        }
        coordinator = new ProxyCoordinator(
            "BUNGEECORD",
            getClass().getClassLoader(),
            gatePlugin.getClass().getClassLoader(),
            getDataFolder().toPath(),
            new ProxyLogger() {
                @Override public void info(String message)  { getLogger().info(message); }
                @Override public void warn(String message)  { getLogger().warning(message); }
                @Override public void error(String message, Throwable throwable) {
                    getLogger().severe(message);
                    if (throwable != null) throwable.printStackTrace();
                }
            }
        );

        try {
            coordinator.enable();
        } catch (IOException exception) {
            getLogger().severe("Failed to enable CraftersBan proxy mode: " + exception.getMessage());
            exception.printStackTrace();
            return;
        }

        getProxy().registerChannel(NetworkPayload.CHANNEL);
        getProxy().getPluginManager().registerListener(this, this);
        telemetryTask = getProxy().getScheduler().schedule(
            this, () -> coordinator.refreshTelemetry(), 5, 5, TimeUnit.MINUTES);
        discordBotTask = getProxy().getScheduler().schedule(this, () -> {
            if (coordinator == null) return;
            if (discordStatTick.getAndIncrement() % 15 == 0) {
                coordinator.refreshDiscordBotStats(
                    getProxy().getOnlineCount(),
                    getProxy().getConfigurationAdapter().getListeners().stream()
                        .mapToInt(net.md_5.bungee.api.config.ListenerInfo::getMaxPlayers)
                        .findFirst().orElse(100)
                );
            }
            for (ProxyKickResult res : coordinator.pollDiscordActions()) {
                if (res.shouldKick()) {
                    enforceKick(res);
                }
                if (res.forwardPayload != null) {
                    forwardToAllServers(res.forwardPayload, null);
                }
            }
        }, 2, 2, TimeUnit.SECONDS);
    }

    @Override
    public void onDisable() {
        if (discordBotTask != null) {
            discordBotTask.cancel();
            discordBotTask = null;
        }
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        getProxy().unregisterChannel(NetworkPayload.CHANNEL);
        if (coordinator != null) {
            coordinator.disable();
        }
    }

    // ── Plugin messaging handler ───────────────────────────────────────────

    @EventHandler
    public void onPluginMessage(PluginMessageEvent event) {
        if (!NetworkPayload.CHANNEL.equals(event.getTag())) {
            return;
        }

        event.setCancelled(true);

        String originServer = null;
        if (event.getSender() instanceof Server) {
            originServer = ((Server) event.getSender()).getInfo().getName();
        }

        int originServerOnline = 0;
        if (originServer != null) {
            ServerInfo originInfo = getProxy().getServerInfo(originServer);
            if (originInfo != null) {
                originServerOnline = originInfo.getPlayers().size();
            }
        }

        // Full pipeline: DB write + ban cache + kick result
        ProxyKickResult result = coordinator.processInboundFull(
            event.getData(), originServer, originServerOnline, getProxy().getOnlineCount());
        if (result == null) {
            return;
        }

        // Proxy-level kick (plugin-messaging path)
        if (result.shouldKick()) {
            enforceKick(result);
        }

        // Drain TCP-triggered kicks that arrived between events
        for (ProxyKickResult tcpResult : coordinator.drainTcpKickResults()) {
            if (tcpResult.shouldKick()) {
                enforceKick(tcpResult);
            }
            if (tcpResult.forwardPayload != null) {
                forwardToAllServers(tcpResult.forwardPayload, null);
            }
        }

        if (result.forwardPayload == null) {
            return;
        }

        NetworkPayload decoded = NetworkCodec.fromBytes(result.forwardPayload);
        if (decoded != null && decoded.getTargetServer() != null && !decoded.getTargetServer().isBlank()) {
            ServerInfo target = getProxy().getServerInfo(decoded.getTargetServer());
            if (target != null) {
                target.sendData(NetworkPayload.CHANNEL, result.forwardPayload, true);
            }
            return;
        }

        forwardToAllServers(result.forwardPayload, originServer);
    }

    // ── Server connect gate ────────────────────────────────────────────────

    @EventHandler
    @SuppressWarnings("deprecation")
    public void onServerConnect(ServerConnectEvent event) {
        if (coordinator == null) {
            return;
        }

        // Drain any TCP kicks that arrived between player events
        for (ProxyKickResult tcpResult : coordinator.drainTcpKickResults()) {
            if (tcpResult.shouldKick()) {
                enforceKick(tcpResult);
            }
            if (tcpResult.forwardPayload != null) {
                forwardToAllServers(tcpResult.forwardPayload, null);
            }
        }

        ProxiedPlayer player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (coordinator.isPlayerVerified(uuid)) {
            Punishment cachedBan = coordinator.checkCachedBan(uuid);
            if (cachedBan != null) {
                event.setCancelled(true);
                player.disconnect(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(
                    coordinator.createNetworkBanMessage(cachedBan)));
            }
            return;
        }

        coordinator.markFirstServerConnectionAttempted(uuid);
        Punishment cachedBan = coordinator.checkCachedBan(uuid);
        if (cachedBan != null) {
            event.setCancelled(true);
            coordinator.markPlayerVerified(uuid);
            player.disconnect(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(
                coordinator.createNetworkBanMessage(cachedBan)));
            return;
        }

        coordinator.markPlayerVerified(uuid);
        String ip = player.getSocketAddress() instanceof InetSocketAddress
            ? ((InetSocketAddress) player.getSocketAddress()).getAddress().getHostAddress()
            : null;

        getProxy().getScheduler().runAsync(this, () -> {
            Punishment punishment = coordinator.findActiveNetworkBan(uuid, ip);
            if (punishment != null && punishment.isActive() && !punishment.isExpired()) {
                coordinator.cacheBan(uuid, punishment);
                if (player.isConnected()) {
                    player.disconnect(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(
                        coordinator.createNetworkBanMessage(punishment)));
                }
            }
        });
    }

    // ── Disconnect & Join sync ─────────────────────────────────────────────

    @EventHandler
    public void onPostLogin(PostLoginEvent event) {
        if (coordinator == null) {
            return;
        }
        ProxiedPlayer player = event.getPlayer();
        String ip = player.getSocketAddress() instanceof InetSocketAddress addr
            ? addr.getAddress().getHostAddress()
            : "";
        boolean isProtected = player.hasPermission("craftersban.player.protect");
        getProxy().getScheduler().runAsync(this, () ->
            coordinator.recordPlayerJoin(player.getUniqueId(), player.getName(), ip, isProtected));
    }

    @EventHandler
    public void onPlayerDisconnect(PlayerDisconnectEvent event) {
        if (coordinator == null) {
            return;
        }
        ProxiedPlayer player = event.getPlayer();
        coordinator.removePlayer(player.getUniqueId());
        boolean isProtected = player.hasPermission("craftersban.player.protect");
        getProxy().getScheduler().runAsync(this, () ->
            coordinator.recordPlayerQuit(player.getUniqueId(), player.getName(), isProtected));
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    /**
     * Performs a proxy-level disconnect based on the kick result.
     * UUID ban → disconnect specific player.
     * IP ban  → disconnect every player sharing the banned IP.
     */
    private void enforceKick(ProxyKickResult result) {
        Punishment punishment = result.kickTarget;
        String banMessage = coordinator.createNetworkBanMessage(punishment);

        if (result.kickByIp) {
            String bannedIp = punishment.getIp();
            if (bannedIp == null || bannedIp.isBlank()) {
                return;
            }
            Collection<ProxiedPlayer> online = getProxy().getPlayers();
            for (ProxiedPlayer p : online) {
                if (p.getSocketAddress() instanceof InetSocketAddress) {
                    String playerIp = ((InetSocketAddress) p.getSocketAddress())
                        .getAddress().getHostAddress();
                    if (bannedIp.equals(playerIp)) {
                        p.disconnect(new net.md_5.bungee.api.chat.TextComponent(banMessage));
                    }
                }
            }
        } else {
            UUID targetUuid = punishment.getUuid();
            if (targetUuid == null) {
                return;
            }
            ProxiedPlayer target = getProxy().getPlayer(targetUuid);
            if (target != null && target.isConnected()) {
                target.disconnect(new net.md_5.bungee.api.chat.TextComponent(banMessage));
            }
        }

    }

    private void forwardToAllServers(byte[] payload, String skipServer) {
        for (ServerInfo serverInfo : getProxy().getServers().values()) {
            if (skipServer != null && serverInfo.getName().equalsIgnoreCase(skipServer)) {
                continue;
            }
            serverInfo.sendData(NetworkPayload.CHANNEL, payload, true);
        }
    }
}
