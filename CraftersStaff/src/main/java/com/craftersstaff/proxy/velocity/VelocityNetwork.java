package com.craftersstaff.proxy.velocity;

import com.craftersstaff.proxy.shared.ProxyNetwork;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import net.kyori.adventure.text.Component;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;
import java.util.UUID;

/** Velocity adapter for {@link ProxyNetwork}. */
public final class VelocityNetwork implements ProxyNetwork {

    private final ProxyServer server;
    private final Logger logger;
    private final MinecraftChannelIdentifier channel;

    public VelocityNetwork(ProxyServer server, Logger logger, MinecraftChannelIdentifier channel) {
        this.server = server;
        this.logger = logger;
        this.channel = channel;
    }

    @Override
    public Collection<UUID> onlinePlayers() {
        Collection<Player> players = server.getAllPlayers();
        if (players.isEmpty()) {
            return Collections.emptyList();
        }
        Collection<UUID> ids = new ArrayList<>(players.size());
        for (Player player : players) {
            ids.add(player.getUniqueId());
        }
        return ids;
    }

    @Override
    public String nameOf(UUID player) {
        return server.getPlayer(player).map(target -> target.getUsername()).orElse("");
    }

    @Override
    public UUID findOnline(String name) {
        return server.getPlayer(name).map(target -> target.getUniqueId()).orElse(null);
    }

    @Override
    public String serverOf(UUID player) {
        return server.getPlayer(player)
                .flatMap(target -> target.getCurrentServer())
                .map(connection -> connection.getServerInfo().getName())
                .orElse(null);
    }

    @Override
    public boolean sendToServer(String serverName, byte[] payload) {
        Optional<RegisteredServer> target = server.getServer(serverName);
        if (target.isEmpty() || target.get().getPlayersConnected().isEmpty()) {
            return false;
        }
        target.get().sendPluginMessage(channel, payload);
        return true;
    }

    @Override
    public boolean sendToPlayerServer(UUID player, byte[] payload) {
        String serverName = serverOf(player);
        return serverName != null && sendToServer(serverName, payload);
    }

    @Override
    public void notify(UUID player, String message) {
        server.getPlayer(player).ifPresent(target -> target.sendMessage(Component.text(message)));
    }

    @Override
    public void info(String message) {
        logger.info(message);
    }

    @Override
    public void warn(String message) {
        logger.warn(message);
    }
}
