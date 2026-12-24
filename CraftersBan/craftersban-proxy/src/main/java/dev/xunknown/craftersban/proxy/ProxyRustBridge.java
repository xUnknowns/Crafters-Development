package dev.xunknown.craftersban.proxy;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.gate.BanEnvelopes;
import dev.xunknown.craftersban.network.NetworkPayload;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Proxy-side (~10%) communication bridge to CraftersGate's loaded Rust native core.
 * Replaces {@code ProxyDatabaseManager}, HikariCP, H2, and MySQL Connector/J on BungeeCord and Velocity.
 */
public final class ProxyRustBridge {

    private static final String NATIVE_GATE_CLASS = "com.craftersgate.plugin.natives.NativeGate";

    private final Method processMethod;
    private final Method isLoadedMethod;
    private final ProxyLogger logger;
    private final AtomicLong sequence = new AtomicLong();

    private ProxyRustBridge(Method processMethod, Method isLoadedMethod, ProxyLogger logger) {
        this.processMethod = processMethod;
        this.isLoadedMethod = isLoadedMethod;
        this.logger = logger;
    }

    /** Connects to CraftersGate's loaded {@code NativeGate} on Velocity, BungeeCord, or Waterfall and validates protocol handshake. */
    public static ProxyRustBridge connect(ClassLoader gateLoader, ProxyLogger logger) {
        if (gateLoader == null) {
            return null;
        }
        try {
            Class<?> nativeGate = Class.forName(NATIVE_GATE_CLASS, true, gateLoader);
            Method isLoaded = nativeGate.getMethod("isLoaded");
            if (!Boolean.TRUE.equals(isLoaded.invoke(null))) {
                logger.warn("[CraftersBan] CraftersGate native core is offline on the proxy.");
                return null;
            }
            int remoteProtocol = (Integer) nativeGate.getMethod("protocolVersion").invoke(null);
            if (remoteProtocol != com.craftersgate.api.GateVersions.PROTOCOL_VERSION) {
                logger.error("[CraftersBan] Protocol mismatch with CraftersGate: expected v"
                        + com.craftersgate.api.GateVersions.PROTOCOL_VERSION
                        + ", found v" + remoteProtocol + ". Update CraftersGate and CraftersBan together.", null);
                return null;
            }
            String greeting = (String) nativeGate.getMethod("ping").invoke(null);
            Method process = nativeGate.getMethod("process", byte[].class);
            logger.info("[CraftersBan] Handshake successful with CraftersGate on proxy (protocol v"
                    + remoteProtocol + ", core: " + greeting + ").");
            return new ProxyRustBridge(process, isLoaded, logger);
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                 | InvocationTargetException failure) {
            logger.error("[CraftersBan] Failed to resolve CraftersGate NativeGate on proxy.", failure);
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

    public GateDecision send(GateEnvelope envelope) {
        if (envelope == null) {
            logger.warn("[CraftersBan] Rejected null proxy envelope; action cancelled safely.");
            return GateDecision.cancel(0L, "gate.error.invalid_envelope");
        }
        GateEnvelope sequenced = envelope.at(sequence.incrementAndGet());
        byte[] request;
        try {
            request = sequenced.encode();
        } catch (RuntimeException failure) {
            logger.warn("[CraftersBan] Rejected invalid proxy payload: " + failure.getMessage());
            return GateDecision.cancel(sequenced.seq(), "gate.error.encode_failed: " + failure.getMessage());
        }
        if (request.length > GateWire.MAX_MESSAGE_BYTES) {
            logger.warn("[CraftersBan] Proxy payload size " + request.length + " bytes exceeds CraftersGate limit ("
                    + GateWire.MAX_MESSAGE_BYTES + " bytes); action cancelled safely.");
            return GateDecision.cancel(sequenced.seq(), "gate.error.payload_too_large");
        }

        try {
            Object answer = processMethod.invoke(null, (Object) request);
            byte[] rawAnswer = (byte[]) answer;
            if (rawAnswer == null || rawAnswer.length == 0) {
                logger.warn("[CraftersBan] CraftersGate proxy bridge returned empty response; action cancelled safely.");
                return GateDecision.cancel(sequenced.seq(), "gate.error.empty_decision");
            }
            if (rawAnswer.length > GateWire.MAX_MESSAGE_BYTES) {
                logger.warn("[CraftersBan] CraftersGate proxy decision exceeded size limit; action cancelled safely.");
                return GateDecision.cancel(sequenced.seq(), "gate.error.decision_too_large");
            }
            return GateDecision.decodeOrCancel(rawAnswer);
        } catch (IllegalAccessException | InvocationTargetException | RuntimeException failure) {
            Throwable cause = failure instanceof InvocationTargetException invoked
                    ? invoked.getTargetException()
                    : failure;
            logger.error("[CraftersBan] Proxy Rust bridge failure (safe cancel)", cause);
            return GateDecision.cancel(sequenced.seq(), "gate.error.transport_failure: " + cause.getMessage());
        }
    }

    public String configureStore(ProxyConfig config, Path dataDirectory) throws IOException {
        String requested = config.getDatabaseType().toLowerCase();
        boolean mysql = "mysql".equals(requested) || "mariadb".equals(requested);
        Path sqlitePath = dataDirectory.resolve("database.db").toAbsolutePath();

        if (mysql) {
            GateDecision mysqlDecision = send(BanEnvelopes.storeConfig(
                    GateWire.RecordsBackend.MYSQL,
                    config.getHost(),
                    config.getPort(),
                    config.getName(),
                    config.getUsername(),
                    config.getPassword(),
                    false,
                    sqlitePath.toString()));
            if (mysqlDecision.allowed()) {
                return "mysql";
            }
            logger.warn("MySQL connection failed on the proxy ("
                    + BanEnvelopes.extractFailureDetail(mysqlDecision, mysqlDecision.reason())
                    + "). Falling back to local SQLite storage.");
            config.setDatabaseType("sqlite");
        }

        GateDecision sqliteDecision = send(BanEnvelopes.storeConfig(
                GateWire.RecordsBackend.SQLITE,
                "",
                0,
                "",
                "",
                "",
                false,
                sqlitePath.toString()));
        if (!sqliteDecision.allowed()) {
            throw new IOException("Failed to initialize proxy SQLite store in Rust: "
                    + BanEnvelopes.extractFailureDetail(sqliteDecision, sqliteDecision.reason()));
        }
        return "sqlite";
    }

    public void reportTelemetryConfig(String version, boolean enabled) {
        send(BanEnvelopes.config(version, enabled));
        send(BanEnvelopes.telemetryStatus(version, true, enabled));
    }

    public void reportTelemetryStatus(String version, boolean installed, boolean enabled) {
        send(BanEnvelopes.telemetryStatus(version, installed, enabled));
    }

    public boolean recordPunishment(NetworkPayload payload) {
        Punishment punishment = payload.toPunishment();
        if (punishment == null || punishment.getType() == null) {
            logger.warn("[CraftersBan] Ignored invalid punishment payload with unknown/missing type.");
            return false;
        }
        GateDecision decision = send(BanEnvelopes.punishApply(punishment));
        if (!decision.allowed()) {
            logger.warn("[CraftersBan] Safely cancelled punishment sync due to CraftersGate rejection ("
                    + decision.reason() + ").");
            return false;
        }
        return true;
    }

    public boolean deactivatePunishment(NetworkPayload payload) {
        PunishmentType type;
        try {
            type = payload.getTypePunishment() != null
                    ? PunishmentType.valueOf(payload.getTypePunishment())
                    : null;
        } catch (IllegalArgumentException ignored) {
            logger.warn("[CraftersBan] Ignored invalid punishment removal payload.");
            return false;
        }
        if (type == null) {
            return false;
        }
        UUID targetUuid = safeUuid(payload.getPlayerUuid());
        UUID removedBy = safeUuid(payload.getStaffUuid());
        GateDecision decision = send(BanEnvelopes.punishDeactivateActive(
                targetUuid,
                type,
                payload.getPlayerIp(),
                removedBy,
                payload.getStaff(),
                System.currentTimeMillis()));
        if (!decision.allowed()) {
            logger.warn("[CraftersBan] Safely cancelled punishment removal sync due to CraftersGate rejection ("
                    + decision.reason() + ").");
            return false;
        }
        return true;
    }

    public Punishment getActiveBan(UUID uuid, String ip) {
        long now = System.currentTimeMillis();
        if (uuid != null) {
            GateDecision byUuid = send(BanEnvelopes.punishGetActive(uuid, PunishmentType.BAN, "", now));
            Punishment found = BanEnvelopes.extractFirstPunishment(byUuid).orElse(null);
            if (found != null) {
                return found;
            }
        }
        if (ip != null && !ip.isBlank()) {
            GateDecision byIp = send(BanEnvelopes.punishGetActive(
                    BanEnvelopes.ZERO_UUID, PunishmentType.IP_BAN, ip, now));
            return BanEnvelopes.extractFirstPunishment(byIp).orElse(null);
        }
        return null;
    }

    public void syncLockdown(boolean enabled, String server, String reason, String staff) {
        send(BanEnvelopes.setLockdown(false, enabled, server, reason, staff));
    }

    public GateDecision configureDiscordBot(String configJson, String serverName) {
        return send(BanEnvelopes.discordBotConfig(configJson, serverName));
    }

    public void updateDiscordBotStats(int onlinePlayers, int maxPlayers) {
        BanEnvelopes.BanStats stats = BanEnvelopes.extractStats(send(BanEnvelopes.punishStats(null))).orElse(null);
        int totalBans = stats != null ? (stats.permBans() + stats.tempBans() + stats.ipBans()) : 0;
        int activeBans = stats != null ? stats.activeBans() : 0;
        int totalSanctions = stats != null ? stats.total() : 0;
        send(BanEnvelopes.discordBotStats(onlinePlayers, maxPlayers, totalBans, activeBans, totalSanctions));
    }

    public java.util.List<String> pollDiscordActions() {
        return BanEnvelopes.extractDiscordActions(send(BanEnvelopes.discordBotPoll()));
    }

    public void shutdownDiscordBot() {
        send(BanEnvelopes.discordBotShutdown());
    }

    public void upsertPlayerIp(UUID uuid, String name, String ip) {
        if (uuid == null || name == null || name.isBlank()) {
            return;
        }
        send(BanEnvelopes.playerIpUpsert(uuid, name, ip != null ? ip : "", System.currentTimeMillis()));
    }

    public void recordDiscordPlayerSeen(UUID uuid, String name, boolean online, boolean protectedPlayer) {
        if (name == null || name.isBlank()) {
            return;
        }
        send(BanEnvelopes.discordBotPlayerSeen(uuid, name, online, protectedPlayer));
    }

    private static UUID safeUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return BanEnvelopes.ZERO_UUID;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return BanEnvelopes.ZERO_UUID;
        }
    }
}
