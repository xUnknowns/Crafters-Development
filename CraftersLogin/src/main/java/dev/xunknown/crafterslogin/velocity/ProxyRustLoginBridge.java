package dev.xunknown.crafterslogin.velocity;

import com.craftersgate.api.GateVersions;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import dev.xunknown.crafterslogin.gate.LoginEnvelopes;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Classloader-neutral bridge connecting CraftersLogin Proxy (Velocity / BungeeCord / Waterfall)
 * to CraftersGate's loaded Rust native core.
 */
public final class ProxyRustLoginBridge {

    private static final String NATIVE_GATE_CLASS = "com.craftersgate.plugin.natives.NativeGate";

    private final Method processMethod;
    private final Method isLoadedMethod;
    private final Consumer<String> infoLog;
    private final Consumer<String> errorLog;
    private final AtomicLong sequence = new AtomicLong();

    private ProxyRustLoginBridge(
            Method processMethod,
            Method isLoadedMethod,
            Consumer<String> infoLog,
            Consumer<String> errorLog) {
        this.processMethod = processMethod;
        this.isLoadedMethod = isLoadedMethod;
        this.infoLog = infoLog;
        this.errorLog = errorLog;
    }

    public static ProxyRustLoginBridge connect(
            ClassLoader gateLoader, Consumer<String> infoLog, Consumer<String> errorLog) {
        if (gateLoader == null) {
            return null;
        }
        try {
            Class<?> nativeGate = Class.forName(NATIVE_GATE_CLASS, true, gateLoader);
            Method isLoaded = nativeGate.getMethod("isLoaded");
            if (!Boolean.TRUE.equals(isLoaded.invoke(null))) {
                errorLog.accept("[CraftersLogin] CraftersGate native core is offline on the proxy.");
                return null;
            }
            int remoteProtocol = (Integer) nativeGate.getMethod("protocolVersion").invoke(null);
            if (remoteProtocol != GateVersions.PROTOCOL_VERSION) {
                errorLog.accept("[CraftersLogin] Protocol mismatch with CraftersGate: expected v"
                        + GateVersions.PROTOCOL_VERSION + ", found v" + remoteProtocol
                        + ". Update CraftersGate and CraftersLogin together.");
                return null;
            }
            String greeting = (String) nativeGate.getMethod("ping").invoke(null);
            Method process = nativeGate.getMethod("process", byte[].class);
            infoLog.accept("[CraftersLogin] Handshake successful with CraftersGate on proxy (protocol v"
                    + remoteProtocol + ", core: " + greeting + ").");
            return new ProxyRustLoginBridge(process, isLoaded, infoLog, errorLog);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException failure) {
            errorLog.accept("[CraftersLogin] Failed to resolve CraftersGate NativeGate on proxy: " + failure.getMessage());
            return null;
        }
    }

    public boolean isAvailable() {
        try {
            return Boolean.TRUE.equals(isLoadedMethod.invoke(null));
        } catch (IllegalAccessException | InvocationTargetException ignored) {
            return false;
        }
    }

    public void reportTelemetryConfig(String version, boolean enabled) {
        send(LoginEnvelopes.config(version, enabled));
        send(LoginEnvelopes.telemetryStatus(version, true, enabled));
    }

    public void reportTelemetryStatus(String version, boolean installed, boolean enabled) {
        send(LoginEnvelopes.telemetryStatus(version, installed, enabled));
    }

    @SuppressWarnings("unchecked")
    public boolean configureStore(Map<String, Object> rootConfig, Path dataDirectory) {
        Map<String, Object> db = rootConfig != null && rootConfig.get("database") instanceof Map<?, ?> m
                ? (Map<String, Object>) m
                : Map.of();

        String rawType = str(db.get("type"), "SQLITE").trim().toUpperCase(Locale.ROOT);
        boolean mysql = "MYSQL".equals(rawType) || "MARIADB".equals(rawType);

        Map<String, Object> mysqlMap = db.get("mysql") instanceof Map<?, ?> m ? (Map<String, Object>) m : db;
        String host = str(firstPresent(mysqlMap.get("host"), db.get("host")), "127.0.0.1");
        int port = integer(firstPresent(mysqlMap.get("port"), db.get("port")), 3306);
        String name = str(firstPresent(mysqlMap.get("name"), db.get("database")), "crafterslogin");
        String user = str(firstPresent(mysqlMap.get("username"), db.get("username")), "root");
        String pass = str(firstPresent(mysqlMap.get("password"), db.get("password")), "");
        boolean useSsl = bool(firstPresent(mysqlMap.get("useSSL"), db.get("useSSL")), false);

        Path sqlitePath = dataDirectory.resolve("database.db").toAbsolutePath();

        GateDecision decision = send(LoginEnvelopes.storeConfig(
                mysql ? GateWire.RecordsBackend.MYSQL : GateWire.RecordsBackend.SQLITE,
                host,
                port,
                name,
                user,
                pass,
                useSsl,
                sqlitePath.toString()));
        if (!decision.allowed()) {
            errorLog.accept("[CraftersLogin] Proxy Rust store failed: "
                    + LoginEnvelopes.extractFailureDetail(decision, decision.reason()));
            return false;
        }
        infoLog.accept("[CraftersLogin] Proxy storage initialized (" + (mysql ? "MySQL" : "SQLite") + " via Rust).");
        return true;
    }

    public boolean setPremium(String username, UUID mojangUuid, boolean enabled) {
        GateDecision decision = send(LoginEnvelopes.premiumSet(
                username, mojangUuid, enabled, System.currentTimeMillis()));
        return decision.allowed();
    }

    public Optional<LoginEnvelopes.PremiumInfo> getPremiumInfo(String username) {
        GateDecision decision = send(LoginEnvelopes.premiumGet(username));
        if (!decision.allowed()) {
            return Optional.empty();
        }
        return LoginEnvelopes.extractPremiumInfo(decision);
    }

    public GateDecision send(GateEnvelope envelope) {
        if (envelope == null) {
            return GateDecision.cancel(0L, "gate.error.invalid_envelope");
        }
        GateEnvelope sequenced = envelope.at(sequence.incrementAndGet());
        byte[] request;
        try {
            request = sequenced.encode();
        } catch (RuntimeException failure) {
            return GateDecision.cancel(sequenced.seq(), "gate.error.encode_failed: " + failure.getMessage());
        }
        if (request.length > GateWire.MAX_MESSAGE_BYTES) {
            return GateDecision.cancel(sequenced.seq(), "gate.error.payload_too_large");
        }

        try {
            byte[] rawAnswer = (byte[]) processMethod.invoke(null, (Object) request);
            if (rawAnswer == null || rawAnswer.length == 0 || rawAnswer.length > GateWire.MAX_MESSAGE_BYTES) {
                return GateDecision.cancel(sequenced.seq(), "gate.error.invalid_decision");
            }
            return GateDecision.decodeOrCancel(rawAnswer);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException failure) {
            return GateDecision.cancel(sequenced.seq(), "gate.error.transport_failure");
        }
    }

    private static Object firstPresent(Object a, Object b) {
        return a != null ? a : b;
    }

    private static String str(Object val, String fallback) {
        if (val == null) return fallback;
        String text = val.toString().trim();
        return text.isEmpty() ? fallback : text;
    }

    private static int integer(Object val, int fallback) {
        if (val instanceof Number n) return n.intValue();
        if (val != null) {
            try {
                return Integer.parseInt(val.toString().trim());
            } catch (NumberFormatException ignored) {}
        }
        return fallback;
    }

    private static boolean bool(Object val, boolean fallback) {
        if (val instanceof Boolean b) return b;
        if (val != null) return Boolean.parseBoolean(val.toString().trim());
        return fallback;
    }
}
