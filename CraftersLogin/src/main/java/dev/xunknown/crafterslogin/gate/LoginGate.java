package dev.xunknown.crafterslogin.gate;

import com.craftersgate.api.GateVersions;
import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Classloader-safe communication bridge between CraftersLogin and CraftersGate's native Rust core.
 *
 * <p>Routes database persistence, server identity metadata, brute-force IP guards,
 * password complexity evaluation, non-destructive YAML merging, and consolidated telemetry
 * exclusively through {@code GateTransport#exchange(byte[])}.</p>
 */
public final class LoginGate {

    private static final String PLUGIN_NAME = "CraftersGate";
    private static final String TRANSPORT_CLASS = "com.craftersgate.api.GateTransport";
    private static final String API_CLASS = "com.craftersgate.api.CraftersGateApi";
    private static final String NATIVE_GATE_CLASS = "com.craftersgate.plugin.natives.NativeGate";
    private static final String PREFIX = "[CraftersLogin] ";

    private final JavaPlugin plugin;
    private final ClassLoader gateLoader;
    private final Object transport;
    private final Method exchangeMethod;
    private final Method mergeYamlMethod;
    private final Logger logger;
    private final AtomicLong sequence = new AtomicLong();
    private final String greeting;

    private LoginGate(
            JavaPlugin plugin,
            ClassLoader gateLoader,
            Object transport,
            Method exchangeMethod,
            Method mergeYamlMethod,
            String greeting,
            Logger logger) {
        this.plugin = plugin;
        this.gateLoader = gateLoader;
        this.transport = transport;
        this.exchangeMethod = exchangeMethod;
        this.mergeYamlMethod = mergeYamlMethod;
        this.greeting = greeting != null ? greeting : PLUGIN_NAME;
        this.logger = logger;
    }

    /**
     * Connects to CraftersGate and verifies the native core and wire protocol version.
     * Returns {@code null} with a descriptive severe log if CraftersGate is absent or incompatible.
     */
    public static LoginGate connect(JavaPlugin plugin) {
        Logger logger = plugin.getLogger();
        Plugin gate = plugin.getServer().getPluginManager().getPlugin(PLUGIN_NAME);
        if (gate == null) {
            logger.severe(PREFIX + "CraftersGate is not installed. CraftersLogin requires CraftersGate to run.");
            return null;
        }
        if (!gate.isEnabled()) {
            logger.severe(PREFIX + "CraftersGate is installed but disabled. Check CraftersGate logs first.");
            return null;
        }

        try {
            ClassLoader loader = loaderOf(gate);
            Class<?> apiType = Class.forName(API_CLASS, true, loader);
            Object api = lookup(plugin, apiType);
            String greeting = PLUGIN_NAME;
            if (api != null) {
                Object loaded = apiType.getMethod("isNativeLoaded").invoke(api);
                if (!Boolean.TRUE.equals(loaded)) {
                    logger.severe(PREFIX + "CraftersGate native core is offline. Disabling CraftersLogin safely.");
                    return null;
                }
                int remoteProtocol = (Integer) apiType.getMethod("protocolVersion").invoke(api);
                if (remoteProtocol != GateVersions.PROTOCOL_VERSION) {
                    logger.severe(PREFIX + "Protocol mismatch with CraftersGate: expected v"
                            + GateVersions.PROTOCOL_VERSION + ", found v" + remoteProtocol
                            + ". Update CraftersGate and CraftersLogin together.");
                    return null;
                }
                Object rawGreeting = apiType.getMethod("ping").invoke(api);
                if (rawGreeting instanceof String text && !text.isBlank()) {
                    greeting = text;
                }
            }

            Class<?> transportType = Class.forName(TRANSPORT_CLASS, true, loader);
            Object provider = lookup(plugin, transportType);
            if (provider == null) {
                logger.severe(PREFIX + "CraftersGate did not publish " + TRANSPORT_CLASS + ".");
                return null;
            }
            Method exchange = transportType.getMethod("exchange", byte[].class);

            Method mergeMethod = null;
            try {
                Class<?> nativeType = Class.forName(NATIVE_GATE_CLASS, true, loader);
                mergeMethod = nativeType.getMethod("mergeYaml", String.class, String.class);
            } catch (Exception ignored) {
                // Optional YAML merge helper
            }

            logger.info(PREFIX + "Handshake successful with CraftersGate (protocol v"
                    + GateVersions.PROTOCOL_VERSION + ", core: " + greeting + ").");
            return new LoginGate(plugin, loader, provider, exchange, mergeMethod, greeting, logger);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException failure) {
            logger.log(Level.SEVERE, PREFIX + "CraftersGate API mismatch. Update CraftersGate and CraftersLogin together.", failure);
            return null;
        }
    }

    public String coreGreeting() {
        return greeting;
    }

    public void reportTelemetryConfig(String version, boolean telemetryEnabled) {
        send(LoginEnvelopes.config(version, telemetryEnabled));
        send(LoginEnvelopes.telemetryStatus(version, true, telemetryEnabled));
    }

    public void reportTelemetryStatus(String version, boolean installed, boolean telemetryEnabled) {
        send(LoginEnvelopes.telemetryStatus(version, installed, telemetryEnabled));
    }

    /**
     * Merges missing keys from the bundled YAML resource into {@code targetFile} without
     * overwriting operator edits or comments.
     */
    public void mergeYaml(File targetFile, String resourcePath) {
        if (mergeYamlMethod == null || targetFile == null || resourcePath == null) {
            return;
        }
        try (InputStream stream = plugin.getResource(resourcePath)) {
            if (stream == null) {
                return;
            }
            String defaults = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            Object summary = mergeYamlMethod.invoke(null, targetFile.getAbsolutePath(), defaults);
            if (summary instanceof String text && text.contains("added")) {
                logger.info("[YAML] " + text);
            }
        } catch (IOException | IllegalAccessException | InvocationTargetException ex) {
            logger.warning("[YAML] Failed merging " + resourcePath + ": " + ex.getMessage());
        }
    }

    public GateDecision configureStore(FileConfiguration config, Path dataDirectory) {
        Objects.requireNonNull(config, "config");
        String rawType = config.getString("database.type", "SQLITE").trim().toUpperCase(Locale.ROOT);
        boolean mysql = "MYSQL".equals(rawType) || "MARIADB".equals(rawType);

        String host = firstNonBlank(
                config.getString("database.host"),
                config.getString("database.mysql.host"),
                "127.0.0.1");
        int port = config.contains("database.port")
                ? config.getInt("database.port", 3306)
                : config.getInt("database.mysql.port", 3306);
        String dbName = firstNonBlank(
                config.getString("database.name"),
                config.getString("database.database"),
                config.getString("database.mysql.name"),
                "crafterslogin");
        String user = firstNonBlank(
                config.getString("database.username"),
                config.getString("database.mysql.username"),
                "root");
        String password = config.contains("database.password")
                ? config.getString("database.password", "")
                : config.getString("database.mysql.password", "");
        boolean useSsl = config.getBoolean("database.useSSL",
                config.getBoolean("database.mysql.useSSL", false));

        Path sqlitePath = dataDirectory.resolve("database.db").toAbsolutePath();

        GateEnvelope envelope = LoginEnvelopes.storeConfig(
                mysql ? GateWire.RecordsBackend.MYSQL : GateWire.RecordsBackend.SQLITE,
                host,
                port,
                dbName,
                user,
                password,
                useSsl,
                sqlitePath.toString());
        return send(envelope);
    }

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
            logger.warning(PREFIX + "Payload size " + request.length + " bytes exceeds limit ("
                    + GateWire.MAX_MESSAGE_BYTES + "); action cancelled safely.");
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
            logger.warning(PREFIX + "CraftersGate returned empty response; action cancelled safely.");
            return GateDecision.cancel(sequenced.seq(), "gate.error.empty_decision");
        }
        if (rawAnswer.length > GateWire.MAX_MESSAGE_BYTES) {
            logger.warning(PREFIX + "CraftersGate response size " + rawAnswer.length + " bytes exceeds limit.");
            return GateDecision.cancel(sequenced.seq(), "gate.error.decision_too_large");
        }

        GateDecision decision = GateDecision.decodeOrCancel(rawAnswer);
        if (!decision.allowed() && decision.reason() != null && decision.reason().startsWith("gate.error.")) {
            logger.warning(PREFIX + "CraftersGate rejected/cancelled action safely: " + decision.reason());
        }
        return decision;
    }

    public static UUID zeroUuid() {
        return LoginEnvelopes.ZERO_UUID;
    }

    private static String firstNonBlank(String... candidates) {
        for (String c : candidates) {
            if (c != null && !c.isBlank()) {
                return c.trim();
            }
        }
        return "";
    }

    private static ClassLoader loaderOf(Plugin gate) {
        ClassLoader loader = gate.getClass().getClassLoader();
        return loader != null ? loader : LoginGate.class.getClassLoader();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static Object lookup(JavaPlugin plugin, Class<?> type) {
        var reg = plugin.getServer().getServicesManager().getRegistration((Class) type);
        return reg == null ? null : reg.getProvider();
    }
}
