package com.craftersgate.proxy.velocity;

import com.craftersgate.plugin.bus.GateBusFrame;
import com.craftersgate.proxy.ProxyGate;
import com.craftersgate.proxy.ProxyTransport;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Velocity's half of the proxy link.
 *
 * <p>One {@code MinecraftChannelIdentifier} for the whole bus: a backend message is forwarded to
 * the gate, and a frame the gate produces goes down the target player's connection. Velocity
 * requires the channel to be registered before it forwards anything, which the plugin does in
 * {@code onProxyInitialize}.</p>
 *
 * <p>Compiled against Velocity 3.1 so the same class loads on the 3.1, 3.3 and 3.4 lines: nothing
 * here uses a method added after 3.1.</p>
 */
final class VelocityTransport implements ProxyTransport {

    /** Same namespace and key the backends register; derived from the shared constant. */
    static final MinecraftChannelIdentifier CHANNEL = MinecraftChannelIdentifier.from(GateBusFrame.CHANNEL);

    private final ProxyServer server;
    private final Logger logger;

    private ProxyGate gate;

    VelocityTransport(ProxyServer server, Logger logger) {
        this.server = server;
        this.logger = logger;
    }

    void bind(ProxyGate gate) {
        this.gate = gate;
    }

    // -----------------------------------------------------------------------------------------
    // Inbound
    // -----------------------------------------------------------------------------------------

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!CHANNEL.getId().equals(event.getIdentifier().getId())) {
            return;
        }
        // A frame from a backend is ours: consume it so no player client ever sees it.
        event.setResult(PluginMessageEvent.ForwardResult.handled());

        if (!(event.getSource() instanceof ServerConnection)) {
            return;
        }
        UUID source = event.getTarget() instanceof Player player ? player.getUniqueId() : null;
        if (gate != null) {
            gate.onBusFrame(source, event.getData());
        }
    }

    // -----------------------------------------------------------------------------------------
    // ProxyTransport
    // -----------------------------------------------------------------------------------------

    @Override
    public String platform() {
        return "velocity";
    }

    @Override
    public Collection<UUID> onlinePlayers() {
        Collection<UUID> ids = new ArrayList<>();
        for (Player player : server.getAllPlayers()) {
            ids.add(player.getUniqueId());
        }
        return ids;
    }

    @Override
    public boolean isOnline(UUID player) {
        return player != null && server.getPlayer(player).isPresent();
    }

    @Override
    public String serverOf(UUID player) {
        if (player == null) {
            return null;
        }
        Optional<Player> online = server.getPlayer(player);
        if (online.isEmpty()) {
            return null;
        }
        return online.get().getCurrentServer()
                .map(connection -> connection.getServerInfo().getName())
                .orElse(null);
    }

    @Override
    public void send(UUID player, byte[] frame) {
        if (player == null) {
            return;
        }
        server.getPlayer(player)
                .flatMap(target -> target.getCurrentServer())
                .ifPresentOrElse(
                        connection -> connection.sendPluginMessage(CHANNEL, frame),
                        () -> logger.debug("[CraftersGate] No backend connection for {}; frame not sent.",
                                player));
    }

    @Override
    public boolean hasPermission(UUID player, String permission) {
        if (player == null || permission == null || permission.isBlank()) {
            return false;
        }
        return server.getPlayer(player).map(p -> p.hasPermission(permission)).orElse(false);
    }

    @Override
    public String nameOf(UUID player) {
        if (player == null) {
            return null;
        }
        return server.getPlayer(player).map(target -> target.getUsername()).orElse(null);
    }
}
