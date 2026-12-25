package com.craftersgate.proxy;

import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.bus.GateBusFrame;
import com.craftersgate.plugin.menu.GateMenu;
import com.craftersgate.plugin.natives.NativeGate;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * CraftersGate on a proxy: the core runs here, the world does not.
 *
 * <p>This is the class that makes the proxy-centric layout work. A proxy has no blocks, no
 * inventories and no players to freeze, so a decision that arrives here is split in two: the
 * effects that need a world are sent down the bus to the backend hosting the subject, and the ones
 * that only need network knowledge (an alert addressed to staff, a staff-chat broadcast) are handed
 * to the satellite running on the proxy.</p>
 *
 * <p>Everything that reaches this class is bytes: the envelope a backend captured, and the decision
 * the Rust core produced. Neither side of the link knows the other exists; the proxy is the only
 * component that knows both.</p>
 *
 * <p>No file is read or written. The proxy is the reason CraftersGate can be zero-config: the
 * database credentials and the thresholds arrive from the satellite over the same bus.</p>
 */
public final class ProxyGate {

    /** Host logging, so proxy builds do not have to adopt {@code java.util.logging}. */
    public interface Log {
        void info(String message);

        /** {@code error} may be {@code null}. */
        void warn(String message, Throwable error);
    }

    /**
     * Effects the proxy applies itself, because the world is not needed to apply them.
     *
     * <p>Implemented by the satellite on the proxy. Returning {@code false} means "not mine", and
     * the effect is logged once as dropped instead of silently disappearing.</p>
     */
    public interface LocalEffects {
        boolean apply(GateEnvelope envelope, GateEffect effect);
    }

    private final Log log;
    private final ProxyTransport transport;

    private volatile LocalEffects localEffects;
    private volatile BiConsumer<UUID, GateBusFrame.Click> menuClicks;

    /** Server names already greeted, so a network of servers logs one line each. */
    private final Set<String> seenServers = ConcurrentHashMap.newKeySet();
    /** Kinds already reported as having no local handler. */
    private final Set<Integer> droppedKinds = ConcurrentHashMap.newKeySet();
    /** One line the first time a click arrives with no satellite listening. */
    private final java.util.concurrent.atomic.AtomicBoolean menuSinkMissing =
            new java.util.concurrent.atomic.AtomicBoolean();

    public ProxyGate(Log log, ProxyTransport transport) {
        this.log = Objects.requireNonNull(log, "log");
        this.transport = Objects.requireNonNull(transport, "transport");
    }

    public ProxyTransport transport() {
        return transport;
    }

    /** Registers the satellite that owns the network-local effects. */
    public void setLocalEffects(LocalEffects effects) {
        this.localEffects = effects;
    }

    /** Registers who receives clicks on menus opened through {@link #openMenu}. */
    public void setMenuClicks(BiConsumer<UUID, GateBusFrame.Click> clicks) {
        this.menuClicks = clicks;
    }

    /** Prints the same banner the Bukkit side prints, so a log shows the same facts either way. */
    public void announce(String version) {
        log.info(" " + "--------------------------------------------------");
        log.info(" CraftersGate v" + version + " | proxy " + transport.platform()
                + " | protocol " + NativeGate.protocolVersion() + " | bus v" + GateWire.VERSION);
        log.info(" " + NativeGate.ping());
        log.info(" " + "--------------------------------------------------");
    }

    // -----------------------------------------------------------------------------------------
    // Decision and routing
    // -----------------------------------------------------------------------------------------

    /**
     * Sends an envelope to the core and routes whatever the core answered.
     *
     * <p>Never throws: an unreadable answer from the core becomes a cancel, which is the same
     * contract the Bukkit side honours.</p>
     */
    public GateDecision dispatch(GateEnvelope envelope) {
        Objects.requireNonNull(envelope, "envelope");
        if (!NativeGate.isLoaded()) {
            return GateDecision.cancel(envelope.seq(), "gate.error.native_not_loaded");
        }

        GateDecision decision;
        try {
            decision = GateDecision.decodeOrCancel(NativeGate.process(envelope.encode()));
        } catch (RuntimeException failure) {
            log.warn("[CraftersGate] The core rejected the envelope: " + failure.getMessage(), failure);
            return GateDecision.cancel(envelope.seq(), "gate.error.core_failure");
        }

        route(envelope, decision);
        return decision;
    }

    /**
     * Class-loader neutral entry point for proxy satellites: decodes, evaluates in Rust, and
     * propagates physical effects down the proxy-to-backend bus.
     */
    public byte[] dispatchBytes(byte[] request) {
        if (request == null || request.length == 0 || request.length > GateWire.MAX_MESSAGE_BYTES) {
            return GateDecision.cancel(0L, "gate.error.invalid_request").encode();
        }
        GateEnvelope envelope;
        try {
            envelope = GateEnvelope.decode(request);
        } catch (RuntimeException malformed) {
            return GateDecision.cancel(0L, "gate.error.malformed_envelope: " + malformed.getMessage()).encode();
        }
        return dispatch(envelope).encode();
    }

    /**
     * Splits a decision between the backend that owns the subject and the satellite here.
     *
     * <p>A physical effect is sent <em>only</em> to the subject's backend: that is the server whose
     * world the effect describes. A local effect never leaves the proxy, because a backend has no
     * database, no staff roster and no message file to resolve it with.</p>
     */
    private void route(GateEnvelope envelope, GateDecision decision) {
        if (decision.effects().isEmpty()) {
            return;
        }

        List<GateEffect> remote = new ArrayList<>(decision.effects().size());
        List<GateEffect> local = new ArrayList<>(decision.effects().size());
        for (GateEffect effect : decision.effects()) {
            (isPhysical(effect.kind()) ? remote : local).add(effect);
        }

        if (!remote.isEmpty()) {
            if (!transport.isOnline(envelope.subject())) {
                // The subject left between the decision and the delivery. There is nothing to act
                // on: replaying it on the next server the player joins would act on a world state
                // the decision no longer describes.
                log.info("[CraftersGate] " + envelope.subject() + " is not online; "
                        + remote.size() + " effect(s) dropped.");
            } else {
                GateDecision subset = new GateDecision(
                        decision.seq(), decision.verdict(), decision.reason(), remote);
                transport.send(envelope.subject(), GateBusFrame.effects(envelope, subset));
            }
        }

        for (GateEffect effect : local) {
            LocalEffects sink = localEffects;
            if (sink == null || !sink.apply(envelope, effect)) {
                reportDropped(effect.kind());
            }
        }
    }

    /**
     * {@code true} when an effect can only happen where the player physically is.
     *
     * <p>The list is written as the exception, not as an allow list: a new physical effect added to
     * the core should reach the backend without this method having to learn about it.</p>
     */
    public static boolean isPhysical(int kind) {
        return switch (kind) {
            case GateWire.EffectKind.NOTICE,
                 GateWire.StaffEffect.FREEZE_CHAT_ROUTE,
                 GateWire.StaffEffect.STAFF_CHAT_BROADCAST,
                 GateWire.StaffEffect.STATE,
                 GateWire.StaffEffect.ALERT -> false;
            default -> true;
        };
    }

    // -----------------------------------------------------------------------------------------
    // Menus
    // -----------------------------------------------------------------------------------------

    /** Asks the backend hosting {@code player} to render {@code menu}. */
    public void openMenu(UUID player, GateMenu menu) {
        Objects.requireNonNull(menu, "menu");
        if (!transport.isOnline(player)) {
            log.info("[CraftersGate] Menu '" + menu.id() + "' for an offline player; not sent.");
            return;
        }
        transport.send(player, GateBusFrame.menuOpen(menu));
    }

    // -----------------------------------------------------------------------------------------
    // Bus
    // -----------------------------------------------------------------------------------------

    /**
     * One frame from a backend.
     *
     * @param source the player whose connection carried it, or {@code null} when the host could not
     *               say
     */
    public void onBusFrame(UUID source, byte[] bytes) {
        GateBusFrame.Frame frame;
        try {
            frame = GateBusFrame.decode(bytes);
        } catch (IllegalArgumentException foreign) {
            // Another plugin speaking on our channel. Its problem, not ours; one line is enough.
            log.warn("[CraftersGate] Ignored a foreign frame on " + GateBusFrame.CHANNEL + ": "
                    + foreign.getMessage(), null);
            return;
        }

        try {
            switch (frame.type()) {
                case GateBusFrame.EVENT -> dispatch(GateBusFrame.eventBody(frame));
                case GateBusFrame.MENU_CLICK -> {
                    GateBusFrame.Click click = GateBusFrame.menuClickBody(frame);
                    BiConsumer<UUID, GateBusFrame.Click> sink = menuClicks;
                    if (sink == null) {
                        if (menuSinkMissing.compareAndSet(false, true)) {
                            log.warn("[CraftersGate] A backend reported a menu click but no "
                                    + "satellite on this proxy listens for them; dropping it.", null);
                        }
                    } else {
                        sink.accept(source, click);
                    }
                }
                case GateBusFrame.HELLO -> hello(GateBusFrame.helloBody(frame));
                case GateBusFrame.WHERE_IS -> whereIs(source, frame);
                case GateBusFrame.AUTH_QUERY -> authQuery(source, frame);
                default -> log.info("[CraftersGate] Ignoring frame type " + frame.type()
                        + " on a proxy.");
            }
        } catch (RuntimeException malformed) {
            log.warn("[CraftersGate] Malformed bus frame: " + malformed.getMessage(), malformed);
        }
    }

    private void hello(GateBusFrame.Hello hello) {
        if (seenServers.add(hello.serverName())) {
            log.info("[CraftersGate] Backend link up: '" + hello.serverName()
                    + "' speaks bus protocol " + hello.protocol() + ".");
        }
    }

    /** A backend asked where a player is; answer on the same connection it used to ask. */
    private void whereIs(UUID source, GateBusFrame.Frame frame) {
        try (var in = frame.stream()) {
            UUID player = UUID.fromString(in.readUTF());
            String server = transport.serverOf(player);
            if (source == null) {
                log.info("[CraftersGate] WHERE_IS for " + player + " arrived without a carrier; "
                        + "no answer is possible on a channel without a connection.");
                return;
            }
            transport.send(source, GateBusFrame.atServer(player, server == null ? "" : server));
        } catch (Exception malformed) {
            log.warn("[CraftersGate] Unreadable WHERE_IS frame: " + malformed.getMessage(), malformed);
        }
    }

    /** A backend asked whether a player is authenticated on the proxy; reply with AUTH_STATE. */
    private void authQuery(UUID source, GateBusFrame.Frame frame) {
        try (var in = frame.stream()) {
            UUID player = UUID.fromString(in.readUTF());
            dispatch(GateEnvelope.of(GateWire.LoginEvent.QUERY_AUTH_STATE, player));
        } catch (Exception malformed) {
            log.warn("[CraftersGate] Unreadable AUTH_QUERY frame: " + malformed.getMessage(), malformed);
        }
    }

    private void reportDropped(int kind) {
        if (droppedKinds.add(kind)) {
            log.warn("[CraftersGate] Effect kind " + kind + " has no handler on this proxy and no "
                    + "satellite claimed it; dropping it from now on.", null);
        }
    }

    /** Diagnostics: the platform string, for a satellite that wants to report it. */
    public String platform() {
        return transport.platform();
    }

    /** Diagnostics: whether a native core is mapped. */
    public boolean nativeReady() {
        return NativeGate.isLoaded();
    }

    /** Diagnostics: the host OS family the binary was staged for. */
    public GatePlatform host() {
        return GatePlatform.current();
    }
}
