package dev.xunknown.craftersban.proxy.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.network.BackendNetworkBridge;
import dev.xunknown.craftersban.proxy.ProxyCoordinator;
import dev.xunknown.craftersban.proxy.ProxyLogger;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.UUID;
import java.nio.file.Path;
import java.util.Optional;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

@Plugin(
    id = "craftersban",
    name = "CraftersBan",
    version = "12.0.0",
    authors = {"xUnknown"}
)
public class CraftersBanVelocityBootstrap {
    private final ProxyServer proxyServer;
    private final Logger logger;
    private final Path dataDirectory;
    private final ChannelIdentifier channelIdentifier;
    private ProxyCoordinator coordinator;

        public CraftersBanVelocityBootstrap(ProxyServer proxyServer, Logger logger, @DataDirectory Path dataDirectory) {
        this.proxyServer = proxyServer;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.channelIdentifier = MinecraftChannelIdentifier.from(BackendNetworkBridge.CHANNEL);
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        coordinator = new ProxyCoordinator(
            "VELOCITY",
            getClass().getClassLoader(),
            dataDirectory,
            new ProxyLogger() {
                @Override
                public void info(String message) {
                    logger.info(message);
                }

                @Override
                public void warn(String message) {
                    logger.warn(message);
                }

                @Override
                public void error(String message, Throwable throwable) {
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
    }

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
            ? proxyServer.getServer(originServer).map(server -> server.getPlayersConnected().size()).orElse(0)
            : 0;
        int networkOnline = proxyServer.getAllPlayers().size();

        byte[] payload = coordinator.processInbound(event.getData(), originServer, originServerOnline, networkOnline);
        if (payload == null) {
            return;
        }

        dev.xunknown.craftersban.network.NetworkPayload decoded =
            dev.xunknown.craftersban.network.NetworkCodec.fromBytes(payload);
        if (decoded != null && decoded.getTargetServer() != null && !decoded.getTargetServer().isBlank()) {
            Optional<RegisteredServer> target = proxyServer.getServer(decoded.getTargetServer());
            target.ifPresent(server -> server.sendPluginMessage(channelIdentifier, payload));
            return;
        }

        for (RegisteredServer server : proxyServer.getAllServers()) {
            if (originServer != null && server.getServerInfo().getName().equalsIgnoreCase(originServer)) {
                continue;
            }
            server.sendPluginMessage(channelIdentifier, payload);
        }
    }

    @Subscribe
    public void onServerPreConnect(ServerPreConnectEvent event) {
        if (coordinator == null) {
            return;
        }

        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // Player already verified - check cache for ban (server switching)
        if (coordinator.isPlayerVerified(uuid)) {
            Punishment cachedBan = coordinator.checkCachedBan(uuid);
            if (cachedBan != null) {
                event.setResult(ServerPreConnectEvent.ServerResult.denied());
                player.disconnect(
                    LegacyComponentSerializer.legacySection().deserialize(coordinator.createNetworkBanMessage(cachedBan))
                );
            }
            return;
        }

        // First connection - check cache synchronously
        coordinator.markFirstServerConnectionAttempted(uuid);
        Punishment cachedBan = coordinator.checkCachedBan(uuid);
        if (cachedBan != null) {
            // Ban found in cache - deny and disconnect
            coordinator.markPlayerVerified(uuid);
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            player.disconnect(
                LegacyComponentSerializer.legacySection().deserialize(coordinator.createNetworkBanMessage(cachedBan))
            );
            return;
        }

        // No ban in cache - allow connection and check async in background
        // This prevents the "loading" hang while still catching bans
        coordinator.markPlayerVerified(uuid);
        String ip = null;
        if (player.getRemoteAddress() instanceof InetSocketAddress) {
            ip = ((InetSocketAddress) player.getRemoteAddress()).getAddress().getHostAddress();
        }
        final String finalIp = ip;
        proxyServer.getScheduler().buildTask(this, () -> {
            Punishment punishment = coordinator.findActiveNetworkBan(uuid, finalIp);
            if (punishment != null && punishment.isActive() && !punishment.isExpired()) {
                coordinator.cacheBan(uuid, punishment);
                // Kick player if still online
                if (player.isActive()) {
                    proxyServer.getScheduler().buildTask(this, () -> {
                        player.disconnect(
                            LegacyComponentSerializer.legacySection().deserialize(coordinator.createNetworkBanMessage(punishment))
                        );
                    }).schedule();
                }
            }
        }).schedule();
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (coordinator == null) {
            return;
        }
        coordinator.removePlayer(event.getPlayer().getUniqueId());
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        proxyServer.getChannelRegistrar().unregister(channelIdentifier);
        if (coordinator != null) {
            coordinator.disable();
        }
    }
}
