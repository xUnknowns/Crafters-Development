package dev.xunknown.craftersban.proxy.bungee;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.network.BackendNetworkBridge;
import dev.xunknown.craftersban.proxy.ProxyCoordinator;
import dev.xunknown.craftersban.proxy.ProxyLogger;
import java.io.IOException;
import java.util.UUID;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.event.ServerConnectEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.event.EventHandler;

public class CraftersBanBungeeBootstrap extends Plugin implements Listener {
    private ProxyCoordinator coordinator;

    @Override
    public void onEnable() {
        coordinator = new ProxyCoordinator(
            "BUNGEECORD",
            getClass().getClassLoader(),
            getDataFolder().toPath(),
            new ProxyLogger() {
                @Override
                public void info(String message) {
                    getLogger().info(message);
                }

                @Override
                public void warn(String message) {
                    getLogger().warning(message);
                }

                @Override
                public void error(String message, Throwable throwable) {
                    getLogger().severe(message);
                    if (throwable != null) {
                        throwable.printStackTrace();
                    }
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

        getProxy().registerChannel(BackendNetworkBridge.CHANNEL);
        getProxy().getPluginManager().registerListener(this, this);
    }

    @Override
    public void onDisable() {
        getProxy().unregisterChannel(BackendNetworkBridge.CHANNEL);
        if (coordinator != null) {
            coordinator.disable();
        }
    }

    @EventHandler
    public void onPluginMessage(PluginMessageEvent event) {
        if (!BackendNetworkBridge.CHANNEL.equals(event.getTag())) {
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

        byte[] payload = coordinator.processInbound(event.getData(), originServer, originServerOnline, getProxy().getOnlineCount());
        if (payload == null) {
            return;
        }

        dev.xunknown.craftersban.network.NetworkPayload decoded =
            dev.xunknown.craftersban.network.NetworkCodec.fromBytes(payload);
        if (decoded != null && decoded.getTargetServer() != null && !decoded.getTargetServer().isBlank()) {
            ServerInfo target = getProxy().getServerInfo(decoded.getTargetServer());
            if (target != null) {
                target.sendData(BackendNetworkBridge.CHANNEL, payload, true);
            }
            return;
        }

        for (ServerInfo serverInfo : getProxy().getServers().values()) {
            if (originServer != null && serverInfo.getName().equalsIgnoreCase(originServer)) {
                continue;
            }
            serverInfo.sendData(BackendNetworkBridge.CHANNEL, payload, true);
        }
    }

    @EventHandler
    @SuppressWarnings("deprecation")
    public void onServerConnect(ServerConnectEvent event) {
        if (coordinator == null) {
            return;
        }

        ProxiedPlayer player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        // Player already verified - check cache for ban (server switching)
        if (coordinator.isPlayerVerified(uuid)) {
            Punishment cachedBan = coordinator.checkCachedBan(uuid);
            if (cachedBan != null) {
                event.setCancelled(true);
                player.disconnect(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(coordinator.createNetworkBanMessage(cachedBan)));
            }
            return;
        }

        // First connection - check cache synchronously
        coordinator.markFirstServerConnectionAttempted(uuid);
        Punishment cachedBan = coordinator.checkCachedBan(uuid);
        if (cachedBan != null) {
            // Ban found in cache - cancel and disconnect
            event.setCancelled(true);
            coordinator.markPlayerVerified(uuid);
            player.disconnect(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(coordinator.createNetworkBanMessage(cachedBan)));
            return;
        }

        // No ban in cache - allow connection and check async in background
        // This prevents the "loading" hang while still catching bans
        coordinator.markPlayerVerified(uuid);
        String ip = player.getSocketAddress() != null ? ((java.net.InetSocketAddress) player.getSocketAddress()).getAddress().getHostAddress() : null;
        getProxy().getScheduler().runAsync(this, () -> {
            Punishment punishment = coordinator.findActiveNetworkBan(uuid, ip);
            if (punishment != null && punishment.isActive() && !punishment.isExpired()) {
                coordinator.cacheBan(uuid, punishment);
                // Kick player if still online
                if (player.isConnected()) {
                    getProxy().getScheduler().runAsync(this, () -> {
                        player.disconnect(net.md_5.bungee.api.chat.TextComponent.fromLegacyText(coordinator.createNetworkBanMessage(punishment)));
                    });
                }
            }
        });
    }

    @EventHandler
    public void onPlayerDisconnect(PlayerDisconnectEvent event) {
        if (coordinator == null) {
            return;
        }
        coordinator.removePlayer(event.getPlayer().getUniqueId());
    }
}
