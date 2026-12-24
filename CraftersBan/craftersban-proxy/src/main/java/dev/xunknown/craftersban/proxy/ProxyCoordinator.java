package dev.xunknown.craftersban.proxy;

import dev.xunknown.craftersban.managers.LockdownManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.network.NetworkCodec;
import dev.xunknown.craftersban.network.NetworkMessage;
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
    private final ClassLoader gateLoader;
    private final Path dataDirectory;
    private final ProxyLogger logger;
    private final LockdownManager lockdownManager = new LockdownManager();
    private ProxyConfig proxyConfig;
    private ProxyRustBridge rustBridge;
    private ProxyTcpServer tcpServer;

    // Cache for verified players (players who have been checked for bans)
    private final Set<UUID> verifiedPlayers = ConcurrentHashMap.newKeySet();
    // Cache for players who have attempted their first server connection
    private final Set<UUID> firstConnectionAttempted = ConcurrentHashMap.newKeySet();
    // Cache for active ban info (UUID -> Punishment) for quick lookup
    private final ConcurrentHashMap<UUID, Punishment> cachedBans = new ConcurrentHashMap<>();
    // Kick results produced by the TCP server thread for Bootstraps to consume
    private final java.util.concurrent.ConcurrentLinkedQueue<ProxyKickResult> pendingTcpKickResults
        = new java.util.concurrent.ConcurrentLinkedQueue<>();
    private volatile long discordLaunchStartedAtMs;
    private volatile boolean discordAwaitingOnline;

    public ProxyCoordinator(String environmentName, ClassLoader classLoader, Path dataDirectory, ProxyLogger logger) {
        this(environmentName, classLoader, null, dataDirectory, logger);
    }

    public ProxyCoordinator(
            String environmentName,
            ClassLoader classLoader,
            ClassLoader gateLoader,
            Path dataDirectory,
            ProxyLogger logger) {
        this.environmentName = environmentName;
        this.classLoader = classLoader;
        this.gateLoader = gateLoader;
        this.dataDirectory = dataDirectory;
        this.logger = logger;
    }

    public void enable() throws IOException {
        Files.createDirectories(dataDirectory);
        ProxyConfigLoader.ensureDefaultFiles(classLoader, dataDirectory);
        proxyConfig = ProxyConfigLoader.load(dataDirectory);

        rustBridge = ProxyRustBridge.connect(gateLoader != null ? gateLoader : classLoader, logger);
        if (rustBridge == null) {
            throw new IOException("CraftersGate native core is required on the proxy for CraftersBan.");
        }
        rustBridge.reportTelemetryConfig("3.4", proxyConfig.isTelemetryEnabled());

        String activeDb = rustBridge.configureStore(proxyConfig, dataDirectory);
        if ("sqlite".equalsIgnoreCase(activeDb)) {
            logger.warn("[CraftersBan] Proxy is using local SQLite storage in Rust. No MySQL server is required.");
        }

        dev.xunknown.craftersban.discord.DiscordBotConfigData botCfg =
            ProxyConfigLoader.loadDiscordBotConfig(dataDirectory, proxyConfig.getNetworkName());
        discordAwaitingOnline = false;
        boolean launched = dev.xunknown.craftersban.discord.DiscordBotConfigData.launchWithStartupChecks(
            botCfg,
            logger::info,
            logger::warn,
            () -> rustBridge.configureDiscordBot(botCfg.toJson(), proxyConfig.getNetworkName())
        );
        if (launched) {
            discordLaunchStartedAtMs = System.currentTimeMillis();
            discordAwaitingOnline = true;
        }

        // ── TCP internal server ───────────────────────────────────────────
        tcpServer = new ProxyTcpServer(logger, proxyConfig, payload -> {
            ProxyKickResult result = processInboundFull(
                NetworkCodec.toBytes(payload), null, 0, 0);
            if (result != null && result.forwardPayload != null) {
                pendingTcpKickResults.offer(result);
            }
        });
        try {
            tcpServer.start();
        } catch (IOException e) {
            logger.warn("[CraftersBan] TCP server failed to start: " + e.getMessage()
                + ". Falling back to plugin-messaging only.");
        }

        logger.info("[CraftersBan] Environment detected: " + environmentName);
        logger.info("[CraftersBan] CraftersBan v3.4 enabled successfully (proxy + Rust mode).");
    }

    public void refreshTelemetry() {
        if (rustBridge != null && proxyConfig != null) {
            rustBridge.reportTelemetryStatus("3.4", true, proxyConfig.isTelemetryEnabled());
        }
    }

    public void refreshDiscordBotStats(int onlinePlayers, int maxPlayers) {
        if (rustBridge != null) {
            rustBridge.updateDiscordBotStats(onlinePlayers, maxPlayers);
        }
    }

    public void recordPlayerJoin(UUID uuid, String name, String ip, boolean protectedPlayer) {
        if (rustBridge != null && uuid != null && name != null && !name.isBlank()) {
            rustBridge.upsertPlayerIp(uuid, name, ip);
            rustBridge.recordDiscordPlayerSeen(uuid, name, true, protectedPlayer);
        }
    }

    public void recordPlayerQuit(UUID uuid, String name, boolean protectedPlayer) {
        if (rustBridge != null && name != null && !name.isBlank()) {
            rustBridge.recordDiscordPlayerSeen(uuid, name, false, protectedPlayer);
        }
    }

    public java.util.List<ProxyKickResult> pollDiscordActions() {
        if (rustBridge == null) {
            return java.util.Collections.emptyList();
        }
        if (discordAwaitingOnline && (System.currentTimeMillis() - discordLaunchStartedAtMs) >= 16_000L) {
            discordAwaitingOnline = false;
            logger.warn("[DiscordBot] Still waiting for Discord Gateway confirmation (check bot token, internet access, or firewall).");
        }
        java.util.List<String> rawActions = rustBridge.pollDiscordActions();
        if (rawActions.isEmpty()) {
            return java.util.Collections.emptyList();
        }
        java.util.List<ProxyKickResult> results = new java.util.ArrayList<>();
        for (String raw : rawActions) {
            dev.xunknown.craftersban.discord.DiscordBotAction act =
                dev.xunknown.craftersban.discord.DiscordBotAction.fromJson(raw);
            if (act == null) {
                continue;
            }
            if (dev.xunknown.craftersban.discord.DiscordBotConfigData.handleStatusAction(
                    act,
                    logger::info,
                    logger::warn,
                    state -> {
                        if ("ONLINE".equals(state) || "ERROR".equals(state)) {
                            discordAwaitingOnline = false;
                        }
                    })) {
                continue;
            }
            Punishment p = act.toPunishment();
            if ("ban".equalsIgnoreCase(act.action)) {
                if (p.getUuid() != null) {
                    cacheBan(p.getUuid(), p);
                }
                String durationText = p.isPermanent() ? "Permanent" : formatSimpleDuration(p.getDuration());
                String serverName = p.getServer() != null ? p.getServer() : proxyConfig.getNetworkName();
                String broadcastMsg = proxyConfig.isBroadcastNetworkWide()
                    ? "\n<dark_gray><strikethrough>          </strikethrough></dark_gray> <gradient:#ff4b4b:#aa0000><bold>NETWORK BAN</bold></gradient> <dark_gray><strikethrough>          </strikethrough></dark_gray>\n<color:#ff5555>"
                        + p.getName() + "</color> <gray>has been banned on</gray> <yellow>" + serverName
                        + "</yellow> <gray>for</gray> <color:#ffaa00>" + durationText
                        + "</color><gray>.</gray>\n<gray>Reason:</gray> <white>" + p.getReason()
                        + "</white>\n<dark_gray><strikethrough>                                                  </strikethrough></dark_gray>\n"
                    : null;
                NetworkPayload payload = NetworkPayload.forPunishmentApplied(p, broadcastMsg);
                byte[] forward = NetworkCodec.toBytes(payload);
                if (p.getType() == PunishmentType.IP_BAN && proxyConfig.isKickFromAllServers()) {
                    results.add(ProxyKickResult.withIpKick(forward, p));
                } else if (proxyConfig.isKickFromAllServers()) {
                    results.add(ProxyKickResult.withUuidKick(forward, p));
                } else {
                    results.add(ProxyKickResult.forwardOnly(forward));
                }
            } else if ("unban".equalsIgnoreCase(act.action)) {
                if (p.getUuid() != null) {
                    removeCachedBan(p.getUuid());
                }
                String serverName = p.getServer() != null ? p.getServer() : proxyConfig.getNetworkName();
                String broadcastMsg = proxyConfig.isBroadcastNetworkWide()
                    ? "\n<dark_gray><strikethrough>          </strikethrough></dark_gray> <gradient:#55ff55:#00aa00><bold>NETWORK UNBAN</bold></gradient> <dark_gray><strikethrough>          </strikethrough></dark_gray>\n<color:#55ff55>"
                        + p.getName() + "</color> <gray>has been pardoned on</gray> <yellow>" + serverName
                        + "</yellow><gray>.</gray>\n<dark_gray><strikethrough>                                                  </strikethrough></dark_gray>\n"
                    : null;
                NetworkPayload payload = NetworkPayload.forPunishmentRemoved(
                    p, broadcastMsg, p.getStaffName(), p.getStaffUuid());
                results.add(ProxyKickResult.forwardOnly(NetworkCodec.toBytes(payload)));
            }
        }
        return results;
    }

    private static String formatSimpleDuration(long millis) {
        if (millis <= 0L) return "0s";
        long s = millis / 1000L;
        long m = s / 60L;
        long h = m / 60L;
        long d = h / 24L;
        if (d > 0) return d + "d" + (h % 24 > 0 ? " " + (h % 24) + "h" : "");
        if (h > 0) return h + "h" + (m % 60 > 0 ? " " + (m % 60) + "m" : "");
        if (m > 0) return m + "m" + (s % 60 > 0 ? " " + (s % 60) + "s" : "");
        return s + "s";
    }

    public void disable() {
        if (rustBridge != null) {
            rustBridge.shutdownDiscordBot();
            rustBridge.reportTelemetryStatus("3.4", false, false);
        }
        if (tcpServer != null) {
            tcpServer.stop();
        }
    }

    /**
     * Returns and clears any {@link ProxyKickResult} objects produced by the TCP
     * server thread.  Bootstraps should call this periodically (e.g. on every
     * plugin-message event) and process the returned kicks.
     */
    public java.util.List<ProxyKickResult> drainTcpKickResults() {
        java.util.List<ProxyKickResult> results = new java.util.ArrayList<>();
        ProxyKickResult r;
        while ((r = pendingTcpKickResults.poll()) != null) {
            results.add(r);
        }
        return results;
    }

    /**
     * Legacy method kept for backwards compatibility.
     * Prefer {@link #processInboundFull} which also returns kick targets.
     */
    public byte[] processInbound(byte[] message, String originServer, int originServerOnline, int networkOnline) {
        ProxyKickResult result = processInboundFull(message, originServer, originServerOnline, networkOnline);
        return result != null ? result.forwardPayload : null;
    }

    /**
     * Full pipeline: deserialize → persist → update cache → build {@link ProxyKickResult}.
     * <p>
     * The result carries:
     * <ul>
     *   <li>{@link ProxyKickResult#forwardPayload} – bytes to relay to all backends</li>
     *   <li>{@link ProxyKickResult#kickTarget}     – non-null when a proxy-level kick is needed</li>
     *   <li>{@link ProxyKickResult#kickByIp}       – true for IP_BAN (kick all matching IPs)</li>
     * </ul>
     */
    public ProxyKickResult processInboundFull(
            byte[] message, String originServer, int originServerOnline, int networkOnline) {
        return processInboundFull(message, originServer, originServerOnline, networkOnline,
                NetworkCodec.MAX_TCP_MESSAGE_BYTES);
    }

    public ProxyKickResult processInboundFull(
            byte[] message, String originServer, int originServerOnline, int networkOnline, int maxBytes) {

        NetworkCodec.DecodeOutcome outcome = NetworkCodec.decode(message, maxBytes);
        if (!outcome.isValid()) {
            logger.warn("[CraftersBan] Rejected inbound payload: " + outcome.errorReason());
            return null;
        }
        NetworkPayload payload = outcome.payload();

        switch (payload.getType()) {
            case PUNISHMENT_APPLIED:
            case PUNISHMENT_REMOVED:
                return processPunishmentMessageFull(payload);
            case LOCKDOWN_TOGGLE:
                return ProxyKickResult.forwardOnly(processLockdownMessage(payload));
            case SYNC_REQUEST:
            default:
                return ProxyKickResult.forwardOnly(message);
        }
    }

    public ProxyConfig getProxyConfig() {
        return proxyConfig;
    }

    public Punishment findActiveNetworkBan(UUID uuid, String ip) {
        if (rustBridge == null) {
            return null;
        }
        return rustBridge.getActiveBan(uuid, ip);
    }

    public String createNetworkBanMessage(Punishment punishment) {
        if (punishment == null) {
            return "You are banned from the network.";
        }

        StringBuilder builder = new StringBuilder();
        builder.append("&cYou are banned from the network.");
        if (punishment.getReason() != null && !punishment.getReason().isBlank()) {
            builder.append("\n&7Reason: &e").append(punishment.getReason());
        }
        if (punishment.getStaffName() != null && !punishment.getStaffName().isBlank()) {
            builder.append("\n&7Staff: &e").append(punishment.getStaffName());
        }
        if (punishment.getType() == PunishmentType.IP_BAN) {
            builder.append("\n&7Type: &eIP Ban");
        } else {
            builder.append("\n&7Type: &eBan");
        }
        if (!punishment.isPermanent() && punishment.getEnd() > 0L) {
            builder.append("\n&7Expires: &e").append(new java.util.Date(punishment.getEnd()));
        }
        return builder.toString().replace('&', '\u00A7');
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


    /**
     * Persists the punishment, updates the proxy-level ban cache immediately,
     * and determines whether a proxy-level kick is required.
     */
    private ProxyKickResult processPunishmentMessageFull(NetworkPayload payload) {
        boolean isApplied = payload.getType() == NetworkMessage.PUNISHMENT_APPLIED;

        if (rustBridge != null) {
            boolean ok = isApplied
                    ? rustBridge.recordPunishment(payload)
                    : rustBridge.deactivatePunishment(payload);
            if (!ok) {
                return null;
            }
        }
        if (!isApplied && payload.getPlayerUuid() != null) {
            try {
                removeCachedBan(UUID.fromString(payload.getPlayerUuid()));
            } catch (IllegalArgumentException ignored) { }
        }

        if (!proxyConfig.isBroadcastNetworkWide()) {
            payload.setBroadcastMessage(null);
        }

        boolean shouldKickAtProxy = isBan(payload) && proxyConfig.isKickFromAllServers();

        if (!shouldKickAtProxy) {
            payload.setKickNetworkWide(Boolean.FALSE);
        }

        byte[] forwardBytes;
        try {
            forwardBytes = NetworkCodec.toBytesChecked(payload, NetworkCodec.MAX_PLUGIN_MESSAGE_BYTES);
        } catch (IllegalArgumentException invalid) {
            logger.warn("[CraftersBan] Forward payload exceeds size limit (" + invalid.getMessage() + "); dropping broadcast/forward.");
            return null;
        }

        // ── Cache + kick ───────────────────────────────────────────────────
        if (isApplied && shouldKickAtProxy) {
            Punishment punishment = payload.toPunishment();
            if (punishment != null && punishment.getUuid() != null) {
                // Cache so ServerConnect checks find the ban instantly (no async DB round-trip)
                cacheBan(punishment.getUuid(), punishment);

                PunishmentType type;
                try {
                    type = PunishmentType.valueOf(payload.getTypePunishment());
                } catch (Exception e) {
                    return ProxyKickResult.forwardOnly(forwardBytes);
                }

                if (type == PunishmentType.IP_BAN) {
                    return ProxyKickResult.withIpKick(forwardBytes, punishment);
                } else if (type == PunishmentType.BAN) {
                    return ProxyKickResult.withUuidKick(forwardBytes, punishment);
                }
            }
        }

        return ProxyKickResult.forwardOnly(forwardBytes);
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
        if (rustBridge != null) {
            rustBridge.syncLockdown(enabled, server, payload.getReason(), payload.getStaff());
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
        try {
            PunishmentType type = PunishmentType.valueOf(payload.getTypePunishment());
            return type == PunishmentType.BAN || type == PunishmentType.IP_BAN;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }
}
