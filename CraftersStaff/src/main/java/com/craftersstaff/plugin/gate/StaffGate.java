package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.managers.ConfigManager;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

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

    private final Object transport;
    private final Method exchange;
    private final Logger logger;
    private final ConfigManager config;
    private final StaffLocalState state;
    private final AtomicLong sequence = new AtomicLong();

    private StaffActuator actuator;
    /** The string the Rust core answered the handshake with; the startup block prints it. */
    private String greeting = PLUGIN_NAME;

    private StaffGate(Object transport, Method exchange, Logger logger, ConfigManager config,
                      StaffLocalState state) {
        this.transport = transport;
        this.exchange = exchange;
        this.logger = logger;
        this.config = config;
        this.state = state;
    }

    /**
     * Resolves the core through the services manager.
     *
     * @return {@code null} when CraftersGate is absent, failed to publish or speaks another build.
     *         The caller is expected to disable the plugin: running without a core would mean two
     *         sources of truth for vanish and freeze.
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
            Class<?> transportType = Class.forName(TRANSPORT_CLASS, true, loaderOf(gate));
            Object provider = lookup(plugin, transportType);
            if (provider == null) {
                logger.severe(PREFIX + "CraftersGate did not publish " + TRANSPORT_CLASS
                        + ". It probably started without a native core; see its console output.");
                return null;
            }

            Method method = transportType.getMethod("exchange", byte[].class);
            StaffGate bridge = new StaffGate(provider, method, logger, config, state);

            String answer = bridge.ping(gate);
            bridge.greeting = answer == null ? PLUGIN_NAME : answer;
            return bridge;
        } catch (ClassNotFoundException | NoSuchMethodException failure) {
            logger.log(Level.SEVERE, PREFIX + "CraftersGate is present but this build of "
                    + "CraftersStaff expects a newer API. Update both plugins together.", failure);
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
            return GateDecision.cancel(envelope.seq(), "gate.error.encode_failed: " + failure.getMessage());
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

        return GateDecision.decodeOrCancel((byte[]) answer);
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

        dispatch(StaffEnvelopes.config(invisibleToMobs, banOnQuit, banCommand));
    }
}
