package dev.xunknown.craftersban.proxy.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.connection.PostLoginEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Dependency;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.network.NetworkCodec;
import dev.xunknown.craftersban.network.NetworkPayload;
import dev.xunknown.craftersban.proxy.ProxyCoordinator;
import dev.xunknown.craftersban.proxy.ProxyKickResult;
import dev.xunknown.craftersban.proxy.ProxyLogger;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.nio.file.Path;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

/**
 * Velocity bootstrap for CraftersBan proxy mode.
 *
 * <p>Compatible with Velocity 3.1.0 – 3.4.x on Java 17+.
 * The only Velocity-specific API used here is the Adventure component system,
 * the scheduler, and the channel registrar – all stable across Velocity 3.x.</p>
 *
 * <h3>Two notification channels</h3>
 * <ol>
 *   <li><b>Plugin messaging</b> – {@link NetworkPayload#CHANNEL}.
 *       Requires a backend player to carry the message.</li>
 *   <li><b>Internal TCP</b> – opened by {@link ProxyCoordinator}.
 *       Works with zero players online on any backend.</li>
 * </ol>
 */
@Plugin(
    id = "craftersban",
    name = "CraftersBan",
    version = "3.4",
    authors = {"Crafters Development"},
    dependencies = {@Dependency(id = "craftersgate")}
)
public class CraftersBanVelocityBootstrap {
    private final ProxyServer proxyServer;
    private final Logger logger;
    private final Path dataDirectory;
    private final ChannelIdentifier channelIdentifier;
    private ProxyCoordinator coordinator;
    private ScheduledTask telemetryTask;
    private ScheduledTask discordBotTask;
    private final java.util.concurrent.atomic.AtomicInteger discordStatTick = new java.util.concurrent.atomic.AtomicInteger();

    public CraftersBanVelocityBootstrap(ProxyServer proxyServer, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxyServer       = proxyServer;
        this.logger            = logger;
        this.dataDirectory     = dataDirectory;
        this.channelIdentifier = MinecraftChannelIdentifier.from(NetworkPayload.CHANNEL);
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        ClassLoader gateLoader = proxyServer.getPluginManager()
                .getPlugin("craftersgate")
                .flatMap(container -> container.getInstance())
                .map(instance -> instance.getClass().getClassLoader())
                .orElse(null);
        if (gateLoader == null) {
            logger.error("[CraftersBan] CraftersGate is required on Velocity to run CraftersBan.");
            return;
        }
        coordinator = new ProxyCoordinator(
            "VELOCITY",
            getClass().getClassLoader(),
            gateLoader,
            dataDirectory,
            new ProxyLogger() {
                @Override public void info(String message)  { logger.info(message); }
                @Override public void warn(String message)  { logger.warn(message); }
                @Override public void error(String message, Throwable throwable) {
                    logger.error(message, throwable);
                }
            }
        );

        try {
            coordinator.enable();
        } catch (IOException exception) {
            logger.error("Failed to enable CraftersBan proxy mode", exception);
            return;
        }

        proxyServer.getChannelRegistrar().register(channelIdentifier);
        telemetryTask = proxyServer.getScheduler()
            .buildTask(this, () -> coordinator.refreshTelemetry())
            .repeat(5, TimeUnit.MINUTES)
            .schedule();
        discordBotTask = proxyServer.getScheduler()
            .buildTask(this, () -> {
                if (coordinator == null) return;
                if (discordStatTick.getAndIncrement() % 15 == 0) {
                    coordinator.refreshDiscordBotStats(
                        proxyServer.getAllPlayers().size(),
                        proxyServer.getConfiguration().getShowMaxPlayers()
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
            })
            .repeat(2, TimeUnit.SECONDS)
            .schedule();
    }

    // ── Plugin messaging handler ───────────────────────────────────────────

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!channelIdentifier.equals(event.getIdentifier())) {
            return;
        }

        event.setResult(PluginMessageEvent.ForwardResult.handled());

        String originServer = null;
        if (event.getSource() instanceof ServerConnection) {
            originServer = ((ServerConnection) event.getSource()).getServerInfo().getName();
        }

        int originServerOnline = originServer != null
            ? proxyServer.getServer(originServer)
                .map(s -> s.getPlayersConnected().size()).orElse(0)
            : 0;

        // Full pipeline: DB write + ban cache + kick result
        ProxyKickResult result = coordinator.processInboundFull(
            event.getData(), originServer, originServerOnline, proxyServer.getAllPlayers().size(),
            NetworkCodec.MAX_PLUGIN_MESSAGE_BYTES);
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
            Optional<RegisteredServer> target = proxyServer.getServer(decoded.getTargetServer());
            target.ifPresent(s -> s.sendPluginMessage(channelIdentifier, result.forwardPayload));
            return;
        }

        forwardToAllServers(result.forwardPayload, originServer);
    }

    // ── Server pre-connect gate ────────────────────────────────────────────

    @Subscribe
    public void onServerPreConnect(ServerPreConnectEvent event) {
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

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (coordinator.isPlayerVerified(uuid)) {
            Punishment cachedBan = coordinator.checkCachedBan(uuid);
            if (cachedBan != null) {
                event.setResult(ServerPreConnectEvent.ServerResult.denied());
                player.disconnect(LegacyComponentSerializer.legacySection()
                    .deserialize(coordinator.createNetworkBanMessage(cachedBan)));
            }
            return;
        }

        coordinator.markFirstServerConnectionAttempted(uuid);
        Punishment cachedBan = coordinator.checkCachedBan(uuid);
        if (cachedBan != null) {
            coordinator.markPlayerVerified(uuid);
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            player.disconnect(LegacyComponentSerializer.legacySection()
                .deserialize(coordinator.createNetworkBanMessage(cachedBan)));
            return;
        }

        String ip = player.getRemoteAddress() instanceof InetSocketAddress
            ? ((InetSocketAddress) player.getRemoteAddress()).getAddress().getHostAddress()
            : null;
        final String finalIp = ip;

        proxyServer.getScheduler().buildTask(this, () -> {
            Punishment punishment = coordinator.findActiveNetworkBan(uuid, finalIp);
            if (punishment != null && punishment.isActive() && !punishment.isExpired()) {
                coordinator.cacheBan(uuid, punishment);
                if (player.isActive()) {
                    // Re-schedule on the task thread to avoid threading concerns
                    proxyServer.getScheduler().buildTask(this, () ->
                        player.disconnect(LegacyComponentSerializer.legacySection()
                            .deserialize(coordinator.createNetworkBanMessage(punishment)))
                    ).schedule();
                }
            }
            coordinator.markPlayerVerified(uuid);
        }).schedule();
    }

    // ── Disconnect & Join sync ─────────────────────────────────────────────

    @Subscribe
    public void onPostLogin(PostLoginEvent event) {
        if (coordinator == null) {
            return;
        }
        Player player = event.getPlayer();
        InetSocketAddress addr = player.getRemoteAddress();
        String ip = (addr != null && addr.getAddress() != null)
            ? addr.getAddress().getHostAddress()
            : "";
        boolean isProtected = player.hasPermission("craftersban.player.protect");
        proxyServer.getScheduler().buildTask(this, () ->
            coordinator.recordPlayerJoin(player.getUniqueId(), player.getUsername(), ip, isProtected)
        ).schedule();
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (coordinator == null) {
            return;
        }
        Player player = event.getPlayer();
        coordinator.removePlayer(player.getUniqueId());
        boolean isProtected = player.hasPermission("craftersban.player.protect");
        proxyServer.getScheduler().buildTask(this, () ->
            coordinator.recordPlayerQuit(player.getUniqueId(), player.getUsername(), isProtected)
        ).schedule();
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (discordBotTask != null) {
            discordBotTask.cancel();
            discordBotTask = null;
        }
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        proxyServer.getChannelRegistrar().unregister(channelIdentifier);
        if (coordinator != null) {
            coordinator.disable();
        }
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
            for (Player p : proxyServer.getAllPlayers()) {
                if (p.getRemoteAddress() instanceof InetSocketAddress) {
                    String playerIp = ((InetSocketAddress) p.getRemoteAddress())
                        .getAddress().getHostAddress();
                    if (bannedIp.equals(playerIp)) {
                        p.disconnect(LegacyComponentSerializer.legacySection()
                            .deserialize(banMessage));
                    }
                }
            }
        } else {
            UUID targetUuid = punishment.getUuid();
            if (targetUuid == null) {
                return;
            }
            proxyServer.getPlayer(targetUuid).ifPresent(p ->
                p.disconnect(LegacyComponentSerializer.legacySection()
                    .deserialize(banMessage)));
        }
    }

    private void forwardToAllServers(byte[] payload, String skipServer) {
        if (payload == null || payload.length > NetworkCodec.MAX_PLUGIN_MESSAGE_BYTES) {
            logger.warn("[CraftersBan] Dropped oversized forward payload on " + NetworkPayload.CHANNEL);
            return;
        }
        for (RegisteredServer server : proxyServer.getAllServers()) {
            if (skipServer != null && server.getServerInfo().getName().equalsIgnoreCase(skipServer)) {
                continue;
            }
            server.sendPluginMessage(channelIdentifier, payload);
        }
    }
}
