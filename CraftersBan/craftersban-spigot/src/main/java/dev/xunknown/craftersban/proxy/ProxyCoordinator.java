package dev.xunknown.craftersban.proxy;

import dev.xunknown.craftersban.managers.LockdownManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.network.NetworkCodec;
import dev.xunknown.craftersban.network.NetworkPayload;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class ProxyCoordinator {
    private final String environmentName;
    private final ClassLoader classLoader;
    private final Path dataDirectory;
    private final ProxyLogger logger;
    private final LockdownManager lockdownManager = new LockdownManager();
    private ProxyConfig proxyConfig;
    private ProxyDatabaseManager databaseManager;

    // Cache for verified players (players who have been checked for bans)
    private final Set<UUID> verifiedPlayers = ConcurrentHashMap.newKeySet();
    // Cache for players who have attempted their first server connection
    private final Set<UUID> firstConnectionAttempted = ConcurrentHashMap.newKeySet();
    // Cache for active ban info (UUID -> Punishment) for quick lookup
    private final ConcurrentHashMap<UUID, Punishment> cachedBans = new ConcurrentHashMap<>();

    public ProxyCoordinator(String environmentName, ClassLoader classLoader, Path dataDirectory, ProxyLogger logger) {
        this.environmentName = environmentName;
        this.classLoader = classLoader;
        this.dataDirectory = dataDirectory;
        this.logger = logger;
    }

    public void enable() throws IOException {
        Files.createDirectories(dataDirectory);
        ProxyConfigLoader.ensureDefaultFiles(classLoader, dataDirectory);
        proxyConfig = ProxyConfigLoader.load(dataDirectory);

        try {
            databaseManager = new ProxyDatabaseManager(logger, dataDirectory, proxyConfig);
            databaseManager.connect();
            databaseManager.initTables();
        } catch (Exception exception) {
            throw new IOException("Failed to initialize proxy database", exception);
        }

        if ("h2".equalsIgnoreCase(databaseManager.getActiveDatabaseType())) {
            logger.warn("[CraftersBan] Proxy is using local H2 storage. No MySQL server is required.");
        }

        logger.info("[CraftersBan] Environment detected: " + environmentName);
        logger.info("[CraftersBan] CraftersBan v1.9 enabled successfully (proxy mode).");
    }

    public void disable() {
        if (databaseManager != null) {
            databaseManager.disconnect();
        }
    }

    public byte[] processInbound(byte[] message, String originServer, int originServerOnline, int networkOnline) {
        NetworkPayload payload = NetworkCodec.fromBytes(message);
        if (payload == null || payload.getType() == null) {
            logger.warn("[CraftersBan] Ignored malformed network payload.");
            return null;
        }

        switch (payload.getType()) {
            case PUNISHMENT_APPLIED:
            case PUNISHMENT_REMOVED:
                return processPunishmentMessage(payload);
            case LOCKDOWN_TOGGLE:
                return processLockdownMessage(payload);
            case SYNC_REQUEST:
            default:
                return message;
        }
    }

    public ProxyConfig getProxyConfig() {
        return proxyConfig;
    }

    public Punishment findActiveNetworkBan(UUID uuid, String ip) {
        if (databaseManager == null) {
            return null;
        }
        return databaseManager.getActiveBan(uuid, ip);
    }

    public String createNetworkBanMessage(Punishment punishment) {
        if (punishment == null) {
            return "You are banned from the network.";
        }

        StringBuilder builder = new StringBuilder();
        builder.append("§cYou are banned from the network.");
        if (punishment.getReason() != null && !punishment.getReason().isBlank()) {
            builder.append("\n§7Reason: §e").append(punishment.getReason());
        }
        if (punishment.getStaffName() != null && !punishment.getStaffName().isBlank()) {
            builder.append("\n§7Staff: §e").append(punishment.getStaffName());
        }
        if (punishment.getType() == PunishmentType.IP_BAN) {
            builder.append("\n§7Type: §eIP Ban");
        } else {
            builder.append("\n§7Type: §eBan");
        }
        if (!punishment.isPermanent() && punishment.getEnd() > 0L) {
            builder.append("\n§7Expires: §e").append(new java.util.Date(punishment.getEnd()));
        }
        return builder.toString();
    }

    /**
     * Check if a player has been verified (ban check completed).
     * Used to prevent duplicate ban checks.
     */
    public boolean isPlayerVerified(UUID uuid) {
        return verifiedPlayers.contains(uuid);
    }

    /**
     * Mark a player as verified (ban check completed).
     */
    public void markPlayerVerified(UUID uuid) {
        verifiedPlayers.add(uuid);
    }

    /**
     * Check if the player has already attempted first server connection.
     */
    public boolean isFirstServerConnectionAttempted(UUID uuid) {
        return firstConnectionAttempted.contains(uuid);
    }

    /**
     * Mark that the player has attempted their first server connection.
     */
    public void markFirstServerConnectionAttempted(UUID uuid) {
        firstConnectionAttempted.add(uuid);
    }

    /**
     * Remove a player from all tracking sets (called on disconnect).
     */
    public void removePlayer(UUID uuid) {
        verifiedPlayers.remove(uuid);
        firstConnectionAttempted.remove(uuid);
        cachedBans.remove(uuid);
    }

    /**
     * Check for active ban from cache (synchronous).
     * Returns the cached punishment if banned, null if not banned or not in cache.
     */
    public Punishment checkCachedBan(UUID uuid) {
        Punishment punishment = cachedBans.get(uuid);
        if (punishment == null) {
            return null;
        }
        // Check if ban has expired
        if (punishment.isExpired()) {
            cachedBans.remove(uuid);
            return null;
        }
        return punishment;
    }

    /**
     * Cache a ban for a player (called when ban is found during async check).
     */
    public void cacheBan(UUID uuid, Punishment punishment) {
        if (punishment != null && punishment.isActive() && !punishment.isExpired()) {
            cachedBans.put(uuid, punishment);
        }
    }

    /**
     * Remove a cached ban (called when ban is removed or expired).
     */
    public void removeCachedBan(UUID uuid) {
        cachedBans.remove(uuid);
    }

    private byte[] processPunishmentMessage(NetworkPayload payload) {
        if (payload.getType() == dev.xunknown.craftersban.network.NetworkMessage.PUNISHMENT_APPLIED) {
            databaseManager.recordPunishment(payload);
        } else {
            databaseManager.deactivatePunishment(payload);
        }

        if (!proxyConfig.isBroadcastNetworkWide()) {
            payload.setBroadcastMessage(null);
        }

        if (isBan(payload) && !proxyConfig.isKickFromAllServers()) {
            payload.setKickNetworkWide(Boolean.FALSE);
        }

        return NetworkCodec.toBytes(payload);
    }

    private byte[] processLockdownMessage(NetworkPayload payload) {
        if (!proxyConfig.isNetworkLockdown()) {
            return null;
        }

        boolean enabled = Boolean.TRUE.equals(payload.getLockdownEnabled());
        String server = payload.getServer() == null ? "network" : payload.getServer();
        if (enabled) {
            lockdownManager.lockServer(server);
            lockdownManager.setLockdownReason(server, payload.getReason());
            lockdownManager.setLockdownStaff(server, payload.getStaff());
        } else {
            lockdownManager.unlockServer(server);
        }

        if (!proxyConfig.isBroadcastNetworkWide()) {
            payload.setBroadcastMessage(null);
        }
        payload.setKickNetworkWide(proxyConfig.isKickFromAllServers());
        return NetworkCodec.toBytes(payload);
    }

    private boolean isBan(NetworkPayload payload) {
        if (payload.getTypePunishment() == null) {
            return false;
        }
        PunishmentType type = PunishmentType.valueOf(payload.getTypePunishment());
        return type == PunishmentType.BAN || type == PunishmentType.IP_BAN;
    }
}
