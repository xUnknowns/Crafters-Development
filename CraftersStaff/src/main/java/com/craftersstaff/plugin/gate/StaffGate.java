package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.utils.PluginInfo;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * The only thing in CraftersStaff that knows CraftersGate exists.
 *
 * <p>Connection happens through the services manager, using <em>CraftersGate's</em> class loader
 * and an interface whose payload is {@code byte[]}. That detail matters: Bukkit gives every plugin
 * its own class loader, so the {@code CraftersGateApi} instance Staff embeds is a different type
 * from the one Gate published. A {@code byte[]} contract has no such problem.</p>
 *
 * <p>Everything below {@link #dispatch(GateEnvelope)} is unchanged CraftersStaff behaviour: the
 * core decides, this class applies.</p>
 */
public final class StaffGate {

    private static final String PLUGIN_NAME = "CraftersGate";
    private static final String TRANSPORT_CLASS = "com.craftersgate.api.GateTransport";
    private static final String API_CLASS = "com.craftersgate.api.CraftersGateApi";
    private static final String PREFIX = "[CraftersStaff] ";
    /** The previous build hardcoded this permission as the whitelist escape hatch. */
    private static final String WHITELIST_BYPASS_PERMISSION = "craftersstaff.bypass.whitelist";
    /** The previous mining listener used this permission to skip a miner entirely. */
    private static final String ALERT_BYPASS_PERMISSION = "craftersstaff.alerts.bypass";

    /**
     * Channel CraftersGate already listens on. Gate uses it for the command bridge, so the update
     * notice borrows the same pipe instead of adding a second registration.
     */
    private static final String BUS_CHANNEL = "craftersstaff:main";

    /** Sub-channel of the update notice, answered by {@code StaffCommandBridge} on the other servers. */
    public static final String UPDATE_NOTICE = "UPDATE_NOTICE";

    private final JavaPlugin plugin;
    private final Object transport;
    private final Method exchange;
    private final Logger logger;
    private final ConfigManager config;
    private final StaffLocalState state;
    private final AtomicLong sequence = new AtomicLong();

    private StaffActuator actuator;
    /** The string the Rust core answered the handshake with; the startup block prints it. */
    private String greeting = PLUGIN_NAME;

    private StaffGate(JavaPlugin plugin, Object transport, Method exchange, Logger logger,
                      ConfigManager config, StaffLocalState state) {
        this.plugin = plugin;
        this.transport = transport;
        this.exchange = exchange;
        this.logger = logger;
        this.config = config;
        this.state = state;
    }

    /**
     * Resolves the core through the services manager and verifies protocol compatibility.
     *
     * @return {@code null} when CraftersGate is absent, failed to publish or speaks another
     *         protocol version. The caller is expected to disable the plugin cleanly.
     */
    public static StaffGate connect(JavaPlugin plugin, ConfigManager config, StaffLocalState state) {
        Logger logger = plugin.getLogger();

        Plugin gate = plugin.getServer().getPluginManager().getPlugin(PLUGIN_NAME);
        if (gate == null) {
            logger.severe(PREFIX + "CraftersGate is not installed. CraftersStaff cannot run: "
                    + "add CraftersGate to the plugins folder and restart.");
            return null;
        }
        if (!gate.isEnabled()) {
            logger.severe(PREFIX + "CraftersGate is installed but not enabled. Check its console "
                    + "output before starting CraftersStaff.");
            return null;
        }

        try {
            ClassLoader gateLoader = loaderOf(gate);
            Class<?> apiType = Class.forName(API_CLASS, true, gateLoader);
            Object api = lookup(plugin, apiType);
            if (api != null) {
                Object loaded = apiType.getMethod("isNativeLoaded").invoke(api);
                if (!Boolean.TRUE.equals(loaded)) {
                    logger.severe(PREFIX + "CraftersGate native core is not loaded. Disabling CraftersStaff safely.");
                    return null;
                }
                int remoteProtocol = (Integer) apiType.getMethod("protocolVersion").invoke(api);
                if (remoteProtocol != com.craftersgate.api.GateVersions.PROTOCOL_VERSION) {
                    logger.severe(PREFIX + "Protocol mismatch with CraftersGate: expected v"
                            + com.craftersgate.api.GateVersions.PROTOCOL_VERSION
                            + ", found v" + remoteProtocol
                            + ". Update CraftersGate and CraftersStaff together.");
                    return null;
                }
            }

            Class<?> transportType = Class.forName(TRANSPORT_CLASS, true, gateLoader);
            Object provider = lookup(plugin, transportType);
            if (provider == null) {
                logger.severe(PREFIX + "CraftersGate did not publish " + TRANSPORT_CLASS
                        + ". It probably started without a native core; see its console output.");
                return null;
            }

            Method method = transportType.getMethod("exchange", byte[].class);
            StaffGate bridge = new StaffGate(plugin, provider, method, logger, config, state);

            String answer = bridge.ping(gate);
            bridge.greeting = answer == null ? PLUGIN_NAME : answer;
            logger.info(PREFIX + "Handshake successful with CraftersGate (protocol v"
                    + com.craftersgate.api.GateVersions.PROTOCOL_VERSION
                    + ", core: " + bridge.greeting + ").");
            return bridge;
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException failure) {
            logger.log(Level.SEVERE, PREFIX + "CraftersGate is present but this build of "
                    + "CraftersStaff expects a compatible API. Update both plugins together.", failure);
            return null;
        }
    }

    /**
     * The class loader that owns CraftersGate's classes.
     *
     * <p>Bukkit gives every plugin its own loader and keeps the getter protected, but the plugin's
     * own main class was loaded by that same loader, so asking the class is equivalent and public.
     * Using Staff's loader instead would find Staff's copy of the API rather than the registered
     * type, which is the whole reason this indirection exists.</p>
     */
    private static ClassLoader loaderOf(Plugin gate) {
        ClassLoader loader = gate.getClass().getClassLoader();
        return loader != null ? loader : StaffGate.class.getClassLoader();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object lookup(JavaPlugin plugin, Class<?> type) {
        var registration = plugin.getServer().getServicesManager().getRegistration((Class) type);
        return registration == null ? null : registration.getProvider();
    }

    /** Best-effort greeting for the startup log; never fatal. */
    private String ping(Plugin gate) {
        try {
            Class<?> apiType = Class.forName(API_CLASS, true, loaderOf(gate));
            Object api = lookup((JavaPlugin) gate, apiType);
            if (api == null) {
                return null;
            }
            return (String) apiType.getMethod("ping").invoke(api);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException | RuntimeException ignored) {
            return null;
        }
    }

    public void attach(StaffActuator actuator) {
        this.actuator = actuator;
    }

    public StaffLocalState state() {
        return state;
    }

    /** The handshake answer produced by gate-core-rust, for the startup block. */
    public String coreGreeting() {
        return greeting;
    }

    public StaffActuator actuator() {
        return actuator;
    }

    /**
     * Evaluates one envelope and applies what came back.
     *
     * <p>The returned decision is the one that was applied, so a command can still log or react to
     * the verdict without a second round trip.</p>
     */
    public GateDecision dispatch(GateEnvelope envelope) {
        GateEnvelope sequenced = envelope.at(sequence.incrementAndGet());
        GateDecision decision = exchange(sequenced);
        if (actuator != null) {
            actuator.apply(sequenced, decision);
        }
        return decision;
    }

    /** Evaluates without applying. Used by listeners that veto the event themselves. */
    public GateDecision exchange(GateEnvelope envelope) {
        byte[] request;
        try {
            request = envelope.encode();
        } catch (RuntimeException failure) {
            logger.warning(PREFIX + "Rejected invalid CraftersGate envelope: " + failure.getMessage());
            return GateDecision.cancel(envelope.seq(), "gate.error.encode_failed: " + failure.getMessage());
        }
        if (request.length > GateWire.MAX_MESSAGE_BYTES) {
            logger.warning(PREFIX + "Payload size " + request.length + " bytes exceeds limit ("
                    + GateWire.MAX_MESSAGE_BYTES + " bytes); action cancelled safely.");
            return GateDecision.cancel(envelope.seq(), "gate.error.payload_too_large");
        }

        Object answer;
        try {
            answer = exchange.invoke(transport, (Object) request);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException failure) {
            Throwable cause = failure instanceof InvocationTargetException invoked
                    ? invoked.getTargetException()
                    : failure;
            logger.log(Level.WARNING, PREFIX + "The CraftersGate bridge failed: " + cause, cause);
            return GateDecision.cancel(envelope.seq(), "gate.error.transport_failure: " + cause);
        }

        byte[] rawAnswer = (byte[]) answer;
        if (rawAnswer == null || rawAnswer.length == 0) {
            logger.warning(PREFIX + "CraftersGate returned an empty decision; action cancelled safely.");
            return GateDecision.cancel(envelope.seq(), "gate.error.empty_decision");
        }
        if (rawAnswer.length > GateWire.MAX_MESSAGE_BYTES) {
            logger.warning(PREFIX + "CraftersGate returned oversized decision (" + rawAnswer.length + " bytes).");
            return GateDecision.cancel(envelope.seq(), "gate.error.decision_too_large");
        }
        return GateDecision.decodeOrCancel(rawAnswer);
    }

    /** Pre-resolved permissions this domain reads. Mirrors {@code staff::perm}. */
    public int flags(Player player) {
        int flags = 0;
        if (player.hasPermission("craftersstaff.vanish.view")) {
            flags |= GateWire.StaffFlags.VANISH_VIEW;
        }
        if (player.hasPermission("craftersstaff.vanish.total")) {
            flags |= GateWire.StaffFlags.VANISH_TOTAL;
        }
        if (allowBypass() && player.hasPermission(bypassPermission())) {
            flags |= GateWire.StaffFlags.FREEZE_BYPASS;
        }
        if (player.hasPermission(WHITELIST_BYPASS_PERMISSION)) {
            flags |= GateWire.StaffFlags.MODE_WHITELIST_BYPASS;
        }
        // The previous mining listener skipped staff with the bypass permission *and* creative
        // players. Both conditions are pre-resolved here so the core never reads a game mode.
        if (player.hasPermission(ALERT_BYPASS_PERMISSION)
                || player.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            flags |= GateWire.StaffFlags.ALERT_BYPASS;
        }
        return flags;
    }

    public boolean allowBypass() {
        return config.getConfig("config").getBoolean("features.freeze.allow-bypass", true);
    }

    /** The permission that makes a player impossible to freeze; configurable in {@code config.yml}. */
    public String bypassPermission() {
        return config.getConfig("config").getString(
                "features.freeze.bypass-permission", "craftersstaff.freeze.bypass");
    }

    /** Envelope for a kind whose payload the caller adds. */
    public GateEnvelope envelope(int kind, Player subject) {
        return GateEnvelope.of(kind, subject.getUniqueId()).withFlags(flags(subject));
    }

    /**
     * Hands the update notice to CraftersGate so the other servers of the network hear about it.
     *
     * <p>Staff has already told the players it can see; this frame names this server precisely so
     * Gate skips it there, which is what keeps the notice from being printed twice on one box.
     * Every other backend receives it and repeats it to its own operators.</p>
     *
     * <p>Delivery needs one online connection to travel on, which plugin messaging makes the only
     * option. With nobody online the notice is pointless anyway, so the call is a no-op.</p>
     *
     * @return {@code true} when the frame left this server
     */
    public boolean relayUpdateNotice(String permission, String current, String latest, String url) {
        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null) {
            return false;
        }

        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeUTF(UPDATE_NOTICE);
            out.writeUTF(serverIdentity());
            out.writeUTF(permission == null ? "" : permission);
            out.writeUTF(current);
            out.writeUTF(latest);
            out.writeUTF(url);
        } catch (IOException impossible) {
            logger.log(Level.FINE, PREFIX + "Could not build the update notice frame", impossible);
            return false;
        }

        try {
            carrier.sendPluginMessage(plugin, BUS_CHANNEL, buffer.toByteArray());
            logger.log(Level.FINE, PREFIX + "Update notice relayed to CraftersGate.");
            return true;
        } catch (RuntimeException unsupported) {
            // A standalone install has no proxy to forward the frame; the local notice stands.
            logger.log(Level.FINE, PREFIX + "Update notice not relayed: " + unsupported.getMessage());
            return false;
        }
    }

    /**
     * This server as the rest of the suite names it.
     *
     * <p>Matches {@code BackendBus} on the Gate side. The port is part of the identity because
     * every Paper backend reports the same {@code getName()}, so the name alone cannot tell two
     * of them apart.</p>
     */
    private static String serverIdentity() {
        return Bukkit.getServer().getName() + "#" + Bukkit.getPort();
    }

    /**
     * Pushes the server configuration the core cannot read by itself.
     *
     * <p>Sent on enable and after every reload. Until it arrives the core keeps its conservative
     * defaults, which match a fresh {@code config.yml}.</p>
     */
    public void configure() {
        FileConfiguration configuration = config.getConfig("config");
        boolean invisibleToMobs = configuration.getBoolean("features.vanish.invisible-to-mobs", false);
        boolean banOnQuit = configuration.getBoolean("features.freeze.ban-on-quit.enabled", true);
        String banCommand = configuration.getString("features.freeze.ban-on-quit.command",
                "ban %player% 10d Avoiding Sanction");
        boolean telemetryEnabled = configuration.getBoolean("telemetry.enabled", true);
        String version = PluginInfo.version(plugin);

        dispatch(StaffEnvelopes.config(invisibleToMobs, banOnQuit, banCommand, telemetryEnabled, version));
        reportTelemetryStatus(telemetryEnabled);
    }

    /**
     * Refreshes CraftersStaff's internal status inside CraftersGate so the consolidated heartbeat
     * knows this satellite is still active. Never performs external HTTP requests.
     */
    public void reportTelemetryStatus() {
        FileConfiguration configuration = config.getConfig("config");
        boolean telemetryEnabled = configuration == null || configuration.getBoolean("telemetry.enabled", true);
        reportTelemetryStatus(telemetryEnabled);
    }

    public void reportTelemetryStatus(boolean enabled) {
        exchange(StaffEnvelopes.telemetryStatus("CraftersStaff", PluginInfo.version(plugin), true, enabled)
                .at(sequence.incrementAndGet()));
    }

    /** Marks CraftersStaff as disabled inside CraftersGate when shutting down cleanly. */
    public void reportDisabled() {
        exchange(StaffEnvelopes.telemetryStatus("CraftersStaff", PluginInfo.version(plugin), true, false)
                .at(sequence.incrementAndGet()));
    }
}
