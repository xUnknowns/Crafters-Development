package com.craftersgate.plugin.bus;

import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.plugin.GateConsole;
import com.craftersgate.plugin.actuator.GateActuator;
import com.craftersgate.plugin.auth.AuthSessionGuard;
import com.craftersgate.plugin.menu.MenuService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;
import org.bukkit.plugin.messaging.PluginMessageListenerRegistration;

import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * The backend end of the proxy link.
 *
 * <p>In a network install CraftersStaff runs only on the proxy and CraftersGate runs here. The
 * proxy owns the core, the database and the decisions; this backend owns the world, so every
 * physical thing a decision asks for arrives as an {@link GateBusFrame#EFFECTS} frame and is
 * applied by the actuator. Menus arrive as {@link GateBusFrame#MENU_OPEN} and are rendered by
 * {@link MenuService}; what this server can see and the proxy cannot (a broken block, the TPS)
 * goes back up as {@link GateBusFrame#EVENT}.</p>
 *
 * <p>Transport is plugin messaging on {@link GateBusFrame#CHANNEL}: no port, no firewall rule, no
 * configuration. The frame always travels on a player connection, which is why the greeting is
 * sent on join and the outgoing direction needs an online player.</p>
 *
 * <p>Nothing here decides anything. An unknown frame type, a foreign plugin writing on our
 * channel or a malformed body is logged and dropped; it never disables the server.</p>
 */
public final class BackendBus implements Listener, PluginMessageListener {

    /** One line per distinct server name, so a proxy sees the topology without log spam. */
    private final Set<String> seenServers = ConcurrentHashMap.newKeySet();
    private final AtomicInteger badFrames = new AtomicInteger();
    private volatile boolean proxyHeard;

    private final Plugin plugin;
    private final Logger logger;
    private final GateActuator actuator;
    private final MenuService menus;
    private final BackendEffects effects;
    private final AuthSessionGuard authGuard;

    private BackendBus(Plugin plugin, GateActuator actuator, AuthSessionGuard authGuard) {
        this.plugin = Objects.requireNonNull(plugin, "plugin");
        this.logger = plugin.getLogger();
        this.actuator = Objects.requireNonNull(actuator, "actuator");
        this.menus = new MenuService(logger, this::relay);
        this.effects = BackendEffects.install(actuator, plugin);
        this.authGuard = authGuard;
    }

    /**
     * Registers the channel, the handlers and the listeners.
     *
     * <p>Called from {@code onEnable}; a second call after a reload is harmless because the
     * messenger reports an already registered channel instead of throwing.</p>
     */
    public static BackendBus install(Plugin plugin, GateActuator actuator, AuthSessionGuard authGuard) {
        BackendBus bus = new BackendBus(plugin, actuator, authGuard);

        Bukkit.getMessenger().registerOutgoingPluginChannel(plugin, GateBusFrame.CHANNEL);
        PluginMessageListenerRegistration registration =
                Bukkit.getMessenger().registerIncomingPluginChannel(plugin, GateBusFrame.CHANNEL, bus);
        if (!registration.isValid()) {
            GateConsole.warn(plugin.getLogger(), "Channel " + GateBusFrame.CHANNEL
                    + " was already registered; the proxy link stays down until the next restart.");
        }

        Bukkit.getPluginManager().registerEvents(bus, plugin);
        Bukkit.getPluginManager().registerEvents(bus.menus, plugin);
        Bukkit.getPluginManager().registerEvents(bus.effects, plugin);

        return bus;
    }

    /** True once a proxy bus frame or HELLO handshake has been received. */
    public boolean hasHeardProxy() {
        return proxyHeard || !seenServers.isEmpty();
    }

    /** The frozen/vanish/snapshot state of this backend, exposed for diagnostics. */
    public BackendEffects effects() {
        return effects;
    }

    /** The menu renderer of this backend, exposed so a satellite can reuse it in standalone mode. */
    public MenuService menus() {
        return menus;
    }

    // -----------------------------------------------------------------------------------------
    // Inbound: what the proxy decided
    // -----------------------------------------------------------------------------------------

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (authGuard != null) {
            authGuard.markPendingOnBackendJoin(player.getUniqueId());
        }
        // The greeting needs a carrier and a player connection is the only one plugin messaging
        // offers, so the first thing a backend does for a player is introduce itself.
        send(player, GateBusFrame.hello(GateBusFrame.PROTOCOL, serverName()));
        send(player, GateBusFrame.authQuery(player.getUniqueId()));
    }

    /**
     * Single entry point for both the channel registration and any satellite that wants to speak
     * the bus itself (a standalone install forwarding an event, for instance).
     */
    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!GateBusFrame.CHANNEL.equals(channel)) {
            return;
        }
        GateBusFrame.Frame frame;
        try {
            frame = GateBusFrame.decode(message);
        } catch (IllegalArgumentException foreign) {
            noteBadFrame(foreign);
            return;
        }

        try {
            proxyHeard = true;
            switch (frame.type()) {
                case GateBusFrame.EFFECTS -> {
                    GateBusFrame.RequestAndDecision body = GateBusFrame.effectsBody(frame);
                    actuator.apply(body.envelope(), body.decision());
                }
                case GateBusFrame.MENU_OPEN -> menus.open(player, GateBusFrame.menuBody(frame));
                case GateBusFrame.HELLO -> hello(GateBusFrame.helloBody(frame));
                default -> GateConsole.debug(logger, "Ignoring bus frame type " + frame.type()
                        + " on a backend.");
            }
        } catch (IllegalArgumentException | com.craftersgate.api.wire.GateCodecException malformed) {
            noteBadFrame(malformed);
        }
    }

    private void hello(GateBusFrame.Hello hello) {
        if (!seenServers.add(hello.serverName())) {
            return;
        }
        GateConsole.info(logger, "Proxy link up: backend '" + hello.serverName()
                + "' speaking bus protocol " + hello.protocol() + ".");
    }

    // -----------------------------------------------------------------------------------------
    // Outbound: what only the backend can see
    // -----------------------------------------------------------------------------------------

    /** Sends a frame up to the proxy on {@code player}'s connection. */
    public void relay(Player player, byte[] payload) {
        send(player, payload);
    }

    /** Sends an event the core must judge. The player is only the carrier. */
    public void relay(Player player, GateEnvelope envelope) {
        send(player, GateBusFrame.event(envelope));
    }

    private void send(Player player, byte[] payload) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            player.sendPluginMessage(plugin, GateBusFrame.CHANNEL, payload);
        } catch (RuntimeException failure) {
            GateConsole.debug(logger, "Could not send a bus frame on "
                    + player.getName() + "'s connection: " + failure.getMessage());
        }
    }

    /** A stable name for this backend, as far as one can be derived without proxy knowledge. */
    private String serverName() {
        return Bukkit.getServer().getName() + "#" + Bukkit.getPort();
    }

    private void noteBadFrame(RuntimeException failure) {
        // One line every fifty frames: a foreign plugin on our channel would otherwise fill the
        // console for as long as it keeps talking.
        if (badFrames.incrementAndGet() % 50 == 1) {
            GateConsole.warn(logger, "Discarded a malformed bus frame (" + failure.getMessage()
                    + "); " + badFrames.get() + " so far.");
        }
    }
}
