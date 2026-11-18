package com.craftersstaff.proxy.bungee;

import com.craftersstaff.proxy.shared.ProxyNetwork;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.logging.Logger;

/** BungeeCord adapter for {@link ProxyNetwork}. */
public final class BungeeNetwork implements ProxyNetwork {

    private final ProxyServer proxy;
    private final Logger logger;
    private final String channel;

    public BungeeNetwork(ProxyServer proxy, Logger logger, String channel) {
        this.proxy = proxy;
        this.logger = logger;
        this.channel = channel;
    }

    @Override
    public Collection<UUID> onlinePlayers() {
        Collection<ProxiedPlayer> players = proxy.getPlayers();
        if (players.isEmpty()) {
            return Collections.emptyList();
        }
        Collection<UUID> ids = new ArrayList<>(players.size());
        for (ProxiedPlayer player : players) {
            ids.add(player.getUniqueId());
        }
        return ids;
    }

    @Override
    public String nameOf(UUID player) {
        ProxiedPlayer online = proxy.getPlayer(player);
        return online == null ? "" : online.getName();
    }

    @Override
    public UUID findOnline(String name) {
        ProxiedPlayer online = proxy.getPlayer(name);
        return online == null ? null : online.getUniqueId();
    }

    @Override
    public String serverOf(UUID player) {
        ProxiedPlayer online = proxy.getPlayer(player);
        Server server = online == null ? null : online.getServer();
        return server == null ? null : server.getInfo().getName();
    }

    @Override
    public boolean sendToServer(String serverName, byte[] payload) {
        ServerInfo target = proxy.getServerInfo(serverName);
        if (target == null || target.getPlayers().isEmpty()) {
            return false;
        }
        target.sendData(channel, payload);
        return true;
    }

    @Override
    public boolean sendToPlayerServer(UUID player, byte[] payload) {
        String serverName = serverOf(player);
        return serverName != null && sendToServer(serverName, payload);
    }

    @Override
    public void notify(UUID player, String message) {
        ProxiedPlayer online = proxy.getPlayer(player);
        if (online != null) {
            // TextComponent is the proxy's own chat class here: with Paper's deprecated
            // bungeecord-chat excluded from the POM, this call is not a deprecation.
            online.sendMessage(new TextComponent(message));
        }
    }

    @Override
    public void info(String message) {
        logger.info(message);
    }

    @Override
    public void warn(String message) {
        logger.warning(message);
    }
}
