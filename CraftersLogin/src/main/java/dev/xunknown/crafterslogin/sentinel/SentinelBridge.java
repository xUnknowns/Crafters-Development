package dev.xunknown.crafterslogin.sentinel;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.hooks.FloodgateHook;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.models.SpawnType;
import org.bukkit.Bukkit;
import org.bukkit.Statistic;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/**
 * CraftersSentinel Bridge — Native Java 17+ WebSocket client connecting CraftersLogin
 * to CraftersSentinel Desktop and Mobile apps through the Cloudflare Workers Hibernation relay.
 */
public final class SentinelBridge {

    private static final String DEFAULT_RELAY_URL = "wss://crafterslogin-relay.ripdeath56.workers.dev";
    private static final int MIN_TOKEN_LENGTH = 8;
    private static final int MAX_BACKOFF_SECONDS = 60;
    private static final int[] BACKOFF_STEPS_SECONDS = {5, 10, 20, 40, 60};

    private final CraftersLogin plugin;
    private final Gson gson = new Gson();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "CraftersSentinel-Bridge");
        t.setDaemon(true);
        return t;
    });

    private final Map<UUID, Long> sessionStartTimes = new ConcurrentHashMap<>();
    private final AtomicLong connectionGeneration = new AtomicLong();
    private final AtomicInteger reconnectAttempt = new AtomicInteger();

    private volatile WebSocket activeSocket;
    private volatile ScheduledFuture<?> keepAliveTask;
    private volatile ScheduledFuture<?> reconnectTask;
    private volatile boolean stopping;

    private volatile boolean enabled;
    private volatile String secretToken = "";
    private volatile String relayUrl = DEFAULT_RELAY_URL;
    private volatile int keepAliveSeconds = 25;
    private volatile String serverId = "";

    public SentinelBridge(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        stopping = false;
        loadAndConnect(true);
    }

    public void reload() {
        stopping = false;
        closeSocketOnly("Configuration reloaded");
        loadAndConnect(false);
    }

    public void shutdown() {
        stopping = true;
        closeSocketOnly("Server shutting down");
        sessionStartTimes.clear();
        scheduler.shutdownNow();
    }

    public String getServerId() {
        return serverId;
    }

    public boolean isConnected() {
        WebSocket socket = activeSocket;
        return socket != null && !socket.isOutputClosed();
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void recordPlayerJoin(Player player) {
        if (player == null) return;
        sessionStartTimes.put(player.getUniqueId(), System.currentTimeMillis());
    }

    public void emitPlayerJoin(Player player) {
        if (player == null || !isConnected()) return;
        PlayerSnapshot snap = captureSnapshot(player);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!isConnected()) return;
            JsonObject msg = new JsonObject();
            msg.addProperty("type", "player_join");
            msg.add("player", buildPlayerJson(snap));
            sendJson(msg);
        });
    }

    public void emitAuthUpdate(Player player, boolean authenticated) {
        if (player == null) return;
        emitAuthUpdate(player.getUniqueId(), player.getName(), authenticated);
    }

    public void emitAuthUpdate(UUID uuid, String username, boolean authenticated) {
        if (uuid == null || !isConnected()) return;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!isConnected()) return;
            boolean premium = resolvePremiumFlag(uuid, username);
            JsonObject msg = new JsonObject();
            msg.addProperty("type", "player_auth_update");
            msg.addProperty("uuid", uuid.toString());
            msg.addProperty("isAuthenticated", authenticated);
            msg.addProperty("isPremium", premium);
            sendJson(msg);
        });
    }

    public void emitPlayerQuit(UUID uuid) {
        if (uuid == null) return;
        sessionStartTimes.remove(uuid);
        if (!isConnected()) return;
        JsonObject msg = new JsonObject();
        msg.addProperty("type", "player_quit");
        msg.addProperty("uuid", uuid.toString());
        sendJson(msg);
    }

    private void loadAndConnect(boolean initialBoot) {
        File sentinelFile = new File(plugin.getDataFolder(), "sentinel.yml");
        if (!sentinelFile.exists()) {
            plugin.saveResource("sentinel.yml", false);
        }
        if (plugin.getLoginGate() != null) {
            plugin.getLoginGate().mergeYaml(sentinelFile, "sentinel.yml");
        }

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(sentinelFile);
        this.enabled = cfg.getBoolean("enabled", false);
        String rawToken = cfg.getString("secret-token", "");
        this.secretToken = rawToken != null ? rawToken.trim() : "";
        String rawRelay = cfg.getString("relay-url", DEFAULT_RELAY_URL);
        this.relayUrl = normalizeRelayUrl(rawRelay);
        this.keepAliveSeconds = Math.max(5, cfg.getInt("keep-alive-seconds", 25));

        if (!this.enabled) {
            if (initialBoot) {
                plugin.getLogger().info("[Sentinel] CraftersSentinel Bridge is disabled in sentinel.yml.");
            } else {
                plugin.getLogger().info("[Sentinel] CraftersSentinel Bridge stopped (disabled in sentinel.yml).");
            }
            return;
        }

        if (this.secretToken.isEmpty() || this.secretToken.length() < MIN_TOKEN_LENGTH) {
            plugin.getLogger().warning("[Sentinel] Bridge is enabled in sentinel.yml, but secret-token is empty or shorter than "
                    + MIN_TOKEN_LENGTH + " characters. Connection skipped.");
            return;
        }

        String resolvedId = resolvePermanentServerId();
        if (resolvedId == null || resolvedId.isBlank()) {
            plugin.getLogger().severe("[Sentinel] Failed to load or generate permanent Server ID from database. Bridge will not start.");
            return;
        }
        this.serverId = resolvedId;

        reconnectAttempt.set(0);
        long generation = connectionGeneration.incrementAndGet();
        openConnection(generation);
    }

    private String resolvePermanentServerId() {
        if (plugin.getRustAuthRepository() == null) {
            return null;
        }
        try {
            return plugin.getRustAuthRepository().getOrCreateServerId();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "[Sentinel] Database error resolving Server ID", e);
            return null;
        }
    }

    private void openConnection(long generation) {
        if (stopping || !enabled || generation != connectionGeneration.get()) {
            return;
        }

        String encodedServerId = urlEncode(serverId);
        String encodedToken = urlEncode(secretToken);
        String fullUrl = relayUrl + "/?serverId=" + encodedServerId + "&token=" + encodedToken + "&role=server";

        URI uri;
        try {
            uri = URI.create(fullUrl);
        } catch (IllegalArgumentException ex) {
            plugin.getLogger().severe("[Sentinel] Invalid relay-url configured in sentinel.yml: " + ex.getMessage());
            return;
        }

        httpClient.newWebSocketBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .buildAsync(uri, new SocketListener(generation))
                .whenComplete((ws, error) -> {
                    if (stopping || generation != connectionGeneration.get()) {
                        if (ws != null) {
                            try {
                                ws.sendClose(WebSocket.NORMAL_CLOSURE, "superseded");
                            } catch (Exception ignored) {}
                        }
                        return;
                    }
                    if (error != null) {
                        plugin.getLogger().warning("[Sentinel] Relay connection failed: " + rootMessage(error));
                        scheduleReconnect(generation);
                        return;
                    }
                    activeSocket = ws;
                    reconnectAttempt.set(0);
                    startKeepAlive(generation, ws);
                    plugin.getLogger().info("[Sentinel] Connected to relay (Server ID: " + serverId + ").");
                });
    }

    private void closeSocketOnly(String reason) {
        connectionGeneration.incrementAndGet();
        cancelBackgroundTimers();
        WebSocket previous = activeSocket;
        activeSocket = null;
        if (previous != null) {
            try {
                previous.sendClose(WebSocket.NORMAL_CLOSURE, reason);
            } catch (Exception ignored) {}
        }
    }

    private void cancelBackgroundTimers() {
        ScheduledFuture<?> ping = keepAliveTask;
        keepAliveTask = null;
        if (ping != null) {
            ping.cancel(false);
        }
        ScheduledFuture<?> retry = reconnectTask;
        reconnectTask = null;
        if (retry != null) {
            retry.cancel(false);
        }
    }

    private void startKeepAlive(long generation, WebSocket ws) {
        ScheduledFuture<?> oldPing = keepAliveTask;
        if (oldPing != null) {
            oldPing.cancel(false);
        }
        keepAliveTask = scheduler.scheduleAtFixedRate(() -> {
            if (stopping || generation != connectionGeneration.get() || activeSocket != ws || ws.isOutputClosed()) {
                return;
            }
            try {
                ws.sendText("ping", true);
            } catch (Exception ex) {
                plugin.getLogger().fine("[Sentinel] Keep-alive send failed: " + ex.getMessage());
            }
        }, keepAliveSeconds, keepAliveSeconds, TimeUnit.SECONDS);
    }

    private void scheduleReconnect(long generation) {
        if (stopping || !enabled || generation != connectionGeneration.get()) {
            return;
        }
        ScheduledFuture<?> existing = reconnectTask;
        if (existing != null && !existing.isDone()) {
            return;
        }

        int index = Math.min(reconnectAttempt.getAndIncrement(), BACKOFF_STEPS_SECONDS.length - 1);
        int delaySeconds = Math.min(MAX_BACKOFF_SECONDS, BACKOFF_STEPS_SECONDS[index]);

        plugin.getLogger().info("[Sentinel] Reconnecting to relay in " + delaySeconds + "s...");
        reconnectTask = scheduler.schedule(() -> {
            reconnectTask = null;
            openConnection(generation);
        }, delaySeconds, TimeUnit.SECONDS);
    }

    private void sendJson(JsonObject payload) {
        WebSocket ws = activeSocket;
        if (ws == null || ws.isOutputClosed()) {
            return;
        }
        try {
            ws.sendText(gson.toJson(payload), true);
        } catch (Exception ex) {
            plugin.getLogger().warning("[Sentinel] Failed sending message to relay: " + ex.getMessage());
        }
    }

    private void handleIncomingText(String text) {
        if (text == null) return;
        String trimmed = text.trim();
        if (trimmed.isEmpty() || "pong".equalsIgnoreCase(trimmed) || "ping".equalsIgnoreCase(trimmed)) {
            return;
        }

        JsonObject json;
        try {
            JsonElement parsed = JsonParser.parseString(trimmed);
            if (!parsed.isJsonObject()) {
                return;
            }
            json = parsed.getAsJsonObject();
        } catch (Exception ex) {
            plugin.getLogger().warning("[Sentinel] Ignored malformed JSON from relay: " + ex.getMessage());
            return;
        }

        String type = json.has("type") && !json.get("type").isJsonNull()
                ? json.get("type").getAsString()
                : "";

        switch (type) {
            case "request_sync" -> handleRequestSync();
            case "command" -> handleRemoteCommand(json);
            default -> {
                // Unknown control message; ignore safely
            }
        }
    }

    private void handleRequestSync() {
        // Snapshot Bukkit objects on main thread first, then enrich from Rust DB asynchronously.
        Bukkit.getScheduler().runTask(plugin, () -> {
            List<PlayerSnapshot> snapshots = new ArrayList<>();
            for (Player online : Bukkit.getOnlinePlayers()) {
                snapshots.add(captureSnapshot(online));
            }
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                if (!isConnected()) return;
                JsonArray array = new JsonArray();
                for (PlayerSnapshot snap : snapshots) {
                    array.add(buildPlayerJson(snap));
                }
                JsonObject response = new JsonObject();
                response.addProperty("type", "sync_response");
                response.addProperty("serverId", serverId);
                response.add("players", array);
                sendJson(response);
            });
        });
    }

    private void handleRemoteCommand(JsonObject json) {
        String requestId = json.has("requestId") && !json.get("requestId").isJsonNull()
                ? json.get("requestId").getAsString()
                : "";
        String action = json.has("action") && !json.get("action").isJsonNull()
                ? json.get("action").getAsString().trim().toLowerCase()
                : "";
        String targetUuidRaw = json.has("targetUuid") && !json.get("targetUuid").isJsonNull()
                ? json.get("targetUuid").getAsString().trim()
                : "";

        if (!"forcelogin".equals(action) && !"unregister".equals(action)) {
            sendCommandResult(requestId, false, "Rejected: Only 'forcelogin' and 'unregister' actions are permitted.");
            return;
        }

        UUID targetUuid;
        try {
            targetUuid = UUID.fromString(targetUuidRaw);
        } catch (IllegalArgumentException ex) {
            sendCommandResult(requestId, false, "Invalid targetUuid format.");
            return;
        }

        if ("forcelogin".equals(action)) {
            Bukkit.getScheduler().runTask(plugin, () -> executeForceLogin(requestId, targetUuid));
        } else {
            executeUnregister(requestId, targetUuid);
        }
    }

    private void executeForceLogin(String requestId, UUID targetUuid) {
        Player target = Bukkit.getPlayer(targetUuid);
        if (target == null || !target.isOnline()) {
            sendCommandResult(requestId, false, "Player is not currently online.");
            return;
        }

        String ip = target.getAddress() != null && target.getAddress().getAddress() != null
                ? target.getAddress().getAddress().getHostAddress()
                : "127.0.0.1";

        plugin.setPending2FA(targetUuid, false);
        plugin.getStaffSecurityManager().clearFrozen(targetUuid);
        plugin.getSessionManager().createSession(targetUuid, ip);
        plugin.setAuthenticated(targetUuid, true);

        if (plugin.getConfig().getBoolean("network-sessions.enabled", true)) {
            plugin.getNetworkSessionManager().markAuthenticated(targetUuid, ip);
            plugin.getProxyMessagingManager().sendAuthState(target);
        }

        plugin.getSpawnManager().restoreInventoryAndVisibility(target);
        if (plugin.getConfig().getBoolean("spawn.teleport-to-lobby", true)
                && plugin.getSpawnManager().hasSpawn(SpawnType.JOIN)) {
            plugin.getSpawnManager().teleportToSpawn(target, SpawnType.JOIN);
        } else if (plugin.getConfig().getBoolean("spawn.restore-position", true)) {
            plugin.getSpawnManager().restorePlayer(target);
        }

        MessageManager messages = plugin.getMessageManager();
        target.sendMessage(messages.getMessageNoPrefix("login.success", "player", target.getName()));
        Bukkit.getPluginManager().callEvent(new PlayerLoginSuccessEvent(target, false));

        emitAuthUpdate(target, true);
        sendCommandResult(requestId, true, "Action executed successfully.");
    }

    private void executeUnregister(String requestId, UUID targetUuid) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player online = Bukkit.getPlayer(targetUuid);
            String onlineName = online != null && online.isOnline() ? online.getName() : null;

            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    DatabaseManager db = plugin.getDatabase();
                    Optional<PlayerAccount> accountOpt = db.getAccountByUuid(targetUuid);
                    if (accountOpt.isEmpty() && onlineName != null) {
                        accountOpt = db.getAccountByUsername(onlineName);
                    }
                    if (accountOpt.isEmpty()) {
                        sendCommandResult(requestId, false, "Player account was not found in the database.");
                        return;
                    }

                    PlayerAccount account = accountOpt.get();
                    UUID deleteKey = account.getOfflineUuid() != null ? account.getOfflineUuid() : targetUuid;
                    db.deleteAccount(deleteKey);

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        Player target = Bukkit.getPlayer(targetUuid);
                        if (target != null && target.isOnline()) {
                            plugin.removeAuthenticated(target.getUniqueId());
                            plugin.setPending2FA(target.getUniqueId(), false);
                            plugin.getSessionManager().removeSession(target.getUniqueId());
                            plugin.getSpawnManager().isolatePlayer(target);
                            if (plugin.getSpawnManager().hasSpawn(SpawnType.AUTH)) {
                                plugin.getSpawnManager().teleportToSpawn(target, SpawnType.AUTH);
                            }
                            target.sendMessage(plugin.getMessageManager().getMessage("register.prompt"));
                            emitAuthUpdate(target, false);
                        } else {
                            emitAuthUpdate(targetUuid, account.getUsername(), false);
                        }
                        sendCommandResult(requestId, true, "Action executed successfully.");
                    });
                } catch (SQLException e) {
                    plugin.getLogger().log(Level.WARNING, "[Sentinel] Failed unregister command for " + targetUuid, e);
                    sendCommandResult(requestId, false, "Database error while unregistering account.");
                }
            });
        });
    }

    private void sendCommandResult(String requestId, boolean success, String message) {
        JsonObject result = new JsonObject();
        result.addProperty("type", "command_result");
        result.addProperty("requestId", requestId != null ? requestId : "");
        result.addProperty("success", success);
        result.addProperty("message", message != null ? message : "");
        sendJson(result);
    }

    private PlayerSnapshot captureSnapshot(Player player) {
        UUID uuid = player.getUniqueId();
        long sessionStart = sessionStartTimes.computeIfAbsent(uuid, ignored -> System.currentTimeMillis());
        long firstPlayed = player.getFirstPlayed();
        if (firstPlayed <= 0) {
            firstPlayed = sessionStart;
        }
        long playtimeSec;
        try {
            playtimeSec = Math.max(0L, player.getStatistic(Statistic.PLAY_ONE_MINUTE) / 20L);
        } catch (Throwable ignored) {
            playtimeSec = 0L;
        }
        String ip = player.getAddress() != null && player.getAddress().getAddress() != null
                ? player.getAddress().getAddress().getHostAddress()
                : "";
        FloodgateHook floodgate = plugin.getFloodgateHook();
        boolean bedrock = floodgate != null && floodgate.isAvailable() && floodgate.isBedrockPlayer(player);
        boolean authenticated = plugin.isAuthenticated(uuid);
        boolean premiumHint = plugin.isPremiumAuthenticated(uuid) || plugin.isPremiumAuthenticatedByName(player.getName());

        return new PlayerSnapshot(
                player.getName(),
                uuid,
                premiumHint,
                bedrock,
                authenticated,
                firstPlayed,
                playtimeSec,
                sessionStart,
                ip
        );
    }

    private JsonObject buildPlayerJson(PlayerSnapshot snap) {
        boolean isPremium = snap.premiumHint;
        boolean has2fa = false;
        Set<String> alts = new LinkedHashSet<>();

        DatabaseManager db = plugin.getDatabase();
        if (db != null) {
            try {
                Optional<PlayerAccount> accOpt = db.getAccountByUsername(snap.username);
                if (accOpt.isEmpty()) {
                    accOpt = db.getAccountByUuid(snap.uuid);
                }
                if (accOpt.isPresent()) {
                    PlayerAccount acc = accOpt.get();
                    isPremium = isPremium || acc.isPremium();
                    has2fa = acc.getTotpSecret() != null && !acc.getTotpSecret().isBlank();
                }
                if (!snap.ipAddress.isBlank()) {
                    for (PlayerAccount alt : db.getAccountsByIp(snap.ipAddress)) {
                        if (alt.getUsername() != null && !alt.getUsername().equalsIgnoreCase(snap.username)) {
                            alts.add(alt.getUsername());
                        }
                    }
                }
            } catch (SQLException ex) {
                plugin.getLogger().fine("[Sentinel] Could not enrich player data for " + snap.username + ": " + ex.getMessage());
            }
        }

        JsonArray altArray = new JsonArray();
        for (String alt : alts) {
            altArray.add(alt);
        }

        JsonObject obj = new JsonObject();
        obj.addProperty("username", snap.username);
        obj.addProperty("uuid", snap.uuid.toString());
        obj.addProperty("isPremium", isPremium);
        obj.addProperty("isBedrock", snap.isBedrock);
        obj.addProperty("isAuthenticated", snap.isAuthenticated);
        obj.addProperty("has2FA", has2fa);
        obj.addProperty("firstPlayedMs", snap.firstPlayedMs);
        obj.addProperty("totalPlaytimeSec", snap.totalPlaytimeSec);
        obj.addProperty("sessionStartMs", snap.sessionStartMs);
        obj.addProperty("ipAddress", snap.ipAddress);
        obj.add("altAccounts", altArray);
        return obj;
    }

    private boolean resolvePremiumFlag(UUID uuid, String username) {
        if (plugin.isPremiumAuthenticated(uuid)) {
            return true;
        }
        DatabaseManager db = plugin.getDatabase();
        if (db == null) return false;
        try {
            Optional<PlayerAccount> acc = username != null && !username.isBlank()
                    ? db.getAccountByUsername(username)
                    : db.getAccountByUuid(uuid);
            return acc.map(PlayerAccount::isPremium).orElse(false);
        } catch (SQLException ignored) {
            return false;
        }
    }

    private static String normalizeRelayUrl(String raw) {
        String candidate = (raw == null || raw.isBlank()) ? DEFAULT_RELAY_URL : raw.trim();
        while (candidate.endsWith("/")) {
            candidate = candidate.substring(0, candidate.length() - 1);
        }
        return candidate;
    }

    private static String urlEncode(String value) {
        return URLEncoder.encode(value != null ? value : "", StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String rootMessage(Throwable error) {
        Throwable cursor = error;
        while (cursor.getCause() != null) {
            cursor = cursor.getCause();
        }
        return cursor.getMessage() != null ? cursor.getMessage() : cursor.getClass().getSimpleName();
    }

    private record PlayerSnapshot(
            String username,
            UUID uuid,
            boolean premiumHint,
            boolean isBedrock,
            boolean isAuthenticated,
            long firstPlayedMs,
            long totalPlaytimeSec,
            long sessionStartMs,
            String ipAddress
    ) {}

    private final class SocketListener implements WebSocket.Listener {

        private final long generation;
        private final StringBuilder textBuffer = new StringBuilder();

        SocketListener(long generation) {
            this.generation = generation;
        }

        @Override
        public void onOpen(WebSocket webSocket) {
            webSocket.request(1);
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            textBuffer.append(data);
            if (last) {
                String completed = textBuffer.toString();
                textBuffer.setLength(0);
                handleIncomingText(completed);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            if (activeSocket == webSocket) {
                activeSocket = null;
            }
            cancelKeepAliveIfOwned();
            if (!stopping && generation == connectionGeneration.get()) {
                plugin.getLogger().info("[Sentinel] Disconnected from relay (code " + statusCode
                        + (reason != null && !reason.isBlank() ? ": " + reason : "") + ").");
                scheduleReconnect(generation);
            }
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            if (activeSocket == webSocket) {
                activeSocket = null;
            }
            cancelKeepAliveIfOwned();
            if (!stopping && generation == connectionGeneration.get()) {
                plugin.getLogger().warning("[Sentinel] WebSocket error: " + rootMessage(error));
                scheduleReconnect(generation);
            }
        }

        private void cancelKeepAliveIfOwned() {
            ScheduledFuture<?> ping = keepAliveTask;
            if (ping != null) {
                keepAliveTask = null;
                ping.cancel(false);
            }
        }
    }
}
