package dev.xunknown.craftersban.gate;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import dev.xunknown.craftersban.config.ConfigManager;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Thin (~10%) communication bridge between CraftersBan (Java) and CraftersGate's native Rust core.
 *
 * <p>All SQLite/MySQL persistence, negative caching, lockdown/mutechat/shadowban state, duration
 * parsing/formatting, input validation, track scaling, and external form policy evaluation run
 * inside Rust through {@code byte[]} envelopes.</p>
 */
public final class BanGate {

    private static final String PLUGIN_NAME = "CraftersGate";
    private static final String TRANSPORT_CLASS = "com.craftersgate.api.GateTransport";
    private static final String API_CLASS = "com.craftersgate.api.CraftersGateApi";
    private static final String PREFIX = "[CraftersBan] ";

    private static volatile BanGate activeBridge;

    private final JavaPlugin plugin;
    private final Object transport;
    private final Method exchangeMethod;
    private final Logger logger;
    private final AtomicLong sequence = new AtomicLong();
    private String greeting = PLUGIN_NAME;

    private BanGate(JavaPlugin plugin, Object transport, Method exchangeMethod, Logger logger) {
        this.plugin = plugin;
        this.transport = transport;
        this.exchangeMethod = exchangeMethod;
        this.logger = logger;
    }

    /** Connects to CraftersGate's published byte[] transport and validates protocol handshake; returns null when unavailable. */
    public static BanGate connect(JavaPlugin plugin) {
        Logger logger = plugin.getLogger();
        Plugin gate = plugin.getServer().getPluginManager().getPlugin(PLUGIN_NAME);
        if (gate == null) {
            logger.severe(PREFIX + "CraftersGate is not installed. CraftersBan requires CraftersGate to run safely.");
            return null;
        }
        if (!gate.isEnabled()) {
            logger.severe(PREFIX + "CraftersGate is installed but disabled. Check CraftersGate logs first.");
            return null;
        }

        try {
            ClassLoader gateLoader = loaderOf(gate);
            Class<?> apiType = Class.forName(API_CLASS, true, gateLoader);
            Object api = lookup(plugin, apiType);
            if (api != null) {
                Object loaded = apiType.getMethod("isNativeLoaded").invoke(api);
                if (!Boolean.TRUE.equals(loaded)) {
                    logger.severe(PREFIX + "CraftersGate native core is offline. Disabling CraftersBan safely.");
                    return null;
                }
                int remoteProtocol = (Integer) apiType.getMethod("protocolVersion").invoke(api);
                if (remoteProtocol != com.craftersgate.api.GateVersions.PROTOCOL_VERSION) {
                    logger.severe(PREFIX + "Protocol mismatch with CraftersGate: expected v"
                            + com.craftersgate.api.GateVersions.PROTOCOL_VERSION
                            + ", found v" + remoteProtocol
                            + ". Update CraftersGate and CraftersBan together.");
                    return null;
                }
            }

            Class<?> transportType = Class.forName(TRANSPORT_CLASS, true, gateLoader);
            Object provider = lookup(plugin, transportType);
            if (provider == null) {
                logger.severe(PREFIX + "CraftersGate did not publish " + TRANSPORT_CLASS
                        + ". Check native core startup logs.");
                return null;
            }
            Method exchange = transportType.getMethod("exchange", byte[].class);
            BanGate bridge = new BanGate(plugin, provider, exchange, logger);
            String answer = bridge.ping(gate);
            bridge.greeting = answer == null ? PLUGIN_NAME : answer;
            logger.info(PREFIX + "Handshake successful with CraftersGate (protocol v"
                    + com.craftersgate.api.GateVersions.PROTOCOL_VERSION
                    + ", core: " + bridge.greeting + ").");
            return bridge;
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException failure) {
            logger.log(Level.SEVERE, PREFIX + "CraftersGate API mismatch. Update CraftersGate and CraftersBan together.", failure);
            return null;
        }
    }

    public static void setActive(BanGate gate) {
        activeBridge = gate;
    }

    public static void clearActive() {
        activeBridge = null;
    }

    public static BanGate active() {
        return activeBridge;
    }

    public String coreGreeting() {
        return greeting;
    }

    /** Registers CraftersBan with CraftersGate's consolidated telemetry heartbeat. */
    public void reportTelemetryConfig(String version, boolean telemetryEnabled) {
        send(BanEnvelopes.config(version, telemetryEnabled));
        send(BanEnvelopes.telemetryStatus(version, true, telemetryEnabled));
    }

    /** Refreshes CraftersBan's live satellite heartbeat inside CraftersGate telemetry. */
    public void reportTelemetryStatus(String version, boolean installed, boolean telemetryEnabled) {
        send(BanEnvelopes.telemetryStatus(version, installed, telemetryEnabled));
    }

    /** Configures or restarts CraftersBan's asynchronous Discord bot inside CraftersGate. */
    public GateDecision configureDiscordBot(String configJson, String serverName) {
        return send(BanEnvelopes.discordBotConfig(configJson, serverName));
    }

    /** Updates live placeholder metrics for the Discord bot presence. */
    public void updateDiscordBotStats(
            int onlinePlayers, int maxPlayers, int totalBans, int activeBans, int totalSanctions) {
        send(BanEnvelopes.discordBotStats(onlinePlayers, maxPlayers, totalBans, activeBans, totalSanctions));
    }

    /** Records a player's online status and protection state for Discord autocomplete & rules. */
    public void recordPlayerSeen(UUID uuid, String playerName, boolean online, boolean protectedPlayer) {
        send(BanEnvelopes.discordBotPlayerSeen(uuid, playerName, online, protectedPlayer));
    }

    /** Polls queued Discord-triggered ban/unban sync actions. */
    public java.util.List<String> pollDiscordActions() {
        return BanEnvelopes.extractDiscordActions(send(BanEnvelopes.discordBotPoll()));
    }

    /** Requests clean shutdown of the native Rust Discord bot connection. */
    public void shutdownDiscordBot() {
        send(BanEnvelopes.discordBotShutdown());
    }

    /** Configures or reconnects CraftersBan's dedicated SQL pool inside Rust. */
    public GateDecision configureStore(ConfigManager config, Path dataDirectory) {
        Objects.requireNonNull(config, "config");
        String dbType = config.getDatabaseType();
        boolean mysql = "mysql".equalsIgnoreCase(dbType) || "mariadb".equalsIgnoreCase(dbType);
        Path sqlitePath = dataDirectory.resolve("database.db").toAbsolutePath();

        GateEnvelope envelope = BanEnvelopes.storeConfig(
                mysql ? GateWire.RecordsBackend.MYSQL : GateWire.RecordsBackend.SQLITE,
                config.getDatabaseHost(),
                config.getDatabasePort(),
                config.getDatabaseName(),
                config.getDatabaseUsername(),
                config.getDatabasePassword(),
                false,
                sqlitePath.toString());
        return send(envelope);
    }

    /** Sends an envelope synchronously across the JNI bridge and decodes the Rust decision. */
    public GateDecision send(GateEnvelope envelope) {
        if (envelope == null) {
            logger.warning(PREFIX + "Rejected null CraftersGate envelope; action cancelled safely.");
            return GateDecision.cancel(0L, "gate.error.invalid_envelope");
        }
        GateEnvelope sequenced = envelope.at(sequence.incrementAndGet());
        byte[] request;
        try {
            request = sequenced.encode();
        } catch (RuntimeException failure) {
            logger.warning(PREFIX + "Rejected invalid payload before CraftersGate dispatch: " + failure.getMessage());
            return GateDecision.cancel(sequenced.seq(), "gate.error.encode_failed: " + failure.getMessage());
        }
        if (request.length > GateWire.MAX_MESSAGE_BYTES) {
            logger.warning(PREFIX + "Payload size " + request.length + " bytes exceeds CraftersGate limit ("
                    + GateWire.MAX_MESSAGE_BYTES + " bytes); action cancelled safely.");
            return GateDecision.cancel(sequenced.seq(), "gate.error.payload_too_large");
        }

        Object answer;
        try {
            answer = exchangeMethod.invoke(transport, (Object) request);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException failure) {
            Throwable cause = failure instanceof InvocationTargetException invoked
                    ? invoked.getTargetException()
                    : failure;
            logger.log(Level.WARNING, PREFIX + "CraftersGate transport unavailable/failed (safe cancel): " + cause.getMessage());
            return GateDecision.cancel(sequenced.seq(), "gate.error.transport_failure: " + cause.getMessage());
        }

        byte[] rawAnswer = (byte[]) answer;
        if (rawAnswer == null || rawAnswer.length == 0) {
            logger.warning(PREFIX + "CraftersGate returned empty response (unavailable/timeout); action cancelled safely.");
            return GateDecision.cancel(sequenced.seq(), "gate.error.empty_decision");
        }
        if (rawAnswer.length > GateWire.MAX_MESSAGE_BYTES) {
            logger.warning(PREFIX + "CraftersGate response size " + rawAnswer.length + " bytes exceeds limit; action cancelled safely.");
            return GateDecision.cancel(sequenced.seq(), "gate.error.decision_too_large");
        }

        GateDecision decision = GateDecision.decodeOrCancel(rawAnswer);
        if (!decision.allowed() && decision.reason() != null && decision.reason().startsWith("gate.error.")) {
            logger.warning(PREFIX + "CraftersGate rejected/cancelled action safely: " + decision.reason());
        }
        return decision;
    }

    /** Zero-UUID helper when an envelope is not bound to a specific player subject. */
    public static UUID zeroUuid() {
        return BanEnvelopes.ZERO_UUID;
    }

    private static ClassLoader loaderOf(Plugin gate) {
        ClassLoader loader = gate.getClass().getClassLoader();
        return loader != null ? loader : BanGate.class.getClassLoader();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object lookup(JavaPlugin plugin, Class<?> type) {
        var reg = plugin.getServer().getServicesManager().getRegistration((Class) type);
        return reg == null ? null : reg.getProvider();
    }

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
}
