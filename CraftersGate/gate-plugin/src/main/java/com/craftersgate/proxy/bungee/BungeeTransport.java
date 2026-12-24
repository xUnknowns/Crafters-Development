package com.craftersgate.proxy.bungee;

import com.craftersgate.plugin.GateConsole;
import com.craftersgate.plugin.bus.GateBusFrame;
import com.craftersgate.proxy.ProxyGate;
import com.craftersgate.proxy.ProxyTransport;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.event.EventHandler;

import java.util.ArrayList;
import java.util.Collection;
import java.util.UUID;

/**
 * BungeeCord's half of the proxy link.
 *
 * <p>BungeeCord has no channel objects: a channel is a string, registered once, and a message
 * arrives as an event carrying the tag. Backends answer on the same tag, and a frame to a player
 * leaves through its current {@code ServerInfo}.</p>
 */
final class BungeeTransport implements ProxyTransport, Listener {

    private final ProxyServer proxy;
    private final CraftersGateBungee plugin;

    private ProxyGate gate;

    BungeeTransport(CraftersGateBungee plugin) {
        this.plugin = plugin;
        this.proxy = plugin.getProxy();
    }

    void bind(ProxyGate gate) {
        this.gate = gate;
    }

    // -----------------------------------------------------------------------------------------
    // Inbound
    // -----------------------------------------------------------------------------------------

    @EventHandler
    public void onPluginMessage(PluginMessageEvent event) {
        if (!GateBusFrame.CHANNEL.equals(event.getTag())) {
            return;
        }
        // Only backend traffic is ours; the same tag from a client is not a bus frame.
        if (!(event.getSender() instanceof Server)) {
            return;
        }
        event.setCancelled(true);

        UUID source = event.getReceiver() instanceof ProxiedPlayer player ? player.getUniqueId() : null;
        if (gate != null) {
            gate.onBusFrame(source, event.getData());
        }
    }

    // -----------------------------------------------------------------------------------------
    // ProxyTransport
    // -----------------------------------------------------------------------------------------

    @Override
    public String platform() {
        String name = proxy.getName();
        if (name != null && name.toLowerCase(java.util.Locale.ROOT).contains("waterfall")) {
            return "waterfall";
        }
        try {
            Class.forName("io.github.waterfallmc.waterfall.conf.WaterfallConfiguration",
                    false, plugin.getClass().getClassLoader());
            return "waterfall";
        } catch (Throwable ignored) {
            return "bungeecord";
        }
    }

    @Override
    public Collection<UUID> onlinePlayers() {
        Collection<UUID> ids = new ArrayList<>();
        for (ProxiedPlayer player : proxy.getPlayers()) {
            ids.add(player.getUniqueId());
        }
        return ids;
    }

    @Override
    public boolean isOnline(UUID player) {
        return player != null && proxy.getPlayer(player) != null;
    }

    @Override
    public String serverOf(UUID player) {
        if (player == null) {
            return null;
        }
        ProxiedPlayer online = proxy.getPlayer(player);
        if (online == null || online.getServer() == null) {
            return null;
        }
        return online.getServer().getInfo().getName();
    }

    @Override
    public void send(UUID player, byte[] frame) {
        if (player == null) {
            return;
        }
        ProxiedPlayer online = proxy.getPlayer(player);
        if (online == null) {
            return;
        }
        Server server = online.getServer();
        if (server == null) {
            GateConsole.debug(plugin.getLogger(), online.getName()
                    + " has no backend yet, so the frame was not sent.");
            return;
        }
        server.sendData(GateBusFrame.CHANNEL, frame);
    }

    @Override
    public boolean hasPermission(UUID player, String permission) {
        if (player == null || permission == null || permission.isBlank()) {
            return false;
        }
        ProxiedPlayer online = proxy.getPlayer(player);
        return online != null && online.hasPermission(permission);
    }

    @Override
    public String nameOf(UUID player) {
        if (player == null) {
            return null;
        }
        ProxiedPlayer online = proxy.getPlayer(player);
        return online == null ? null : online.getName();
    }
}
