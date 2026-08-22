package dev.xunknown.crafterslogin.integration;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.models.SessionData;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.sql.SQLException;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;

/**
 * Stateless relay client for the CraftersLogin Cloudflare Worker.
 *
 * <p>The plugin owns the authoritative account/session data. The Worker only
 * relays snapshots and commands over a live WebSocket; it never receives
 * password hashes, TOTP secrets, security answers, session tokens, or database
 * credentials.</p>
 */
public final class CloudflareWorkerBridge {
    private static final int PROTOCOL_VERSION = 1;

    private final CraftersLogin plugin;
    private final Gson gson = new Gson();
    private final HttpClient httpClient = HttpClient.newHttpClient();
    private final AtomicLong sequence = new AtomicLong();
    private final AtomicBoolean reconnectScheduled = new AtomicBoolean();

    private volatile WebSocket socket;
    private volatile boolean stopping;
    private volatile String pendingPairingCode;
    private volatile long pendingPairingExpiresAt;
    private volatile BukkitTask snapshotTask;
    private volatile String partialMessage = "";

    public CloudflareWorkerBridge(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public void start() {
        long intervalSeconds = Math.max(30L,
            plugin.getConfig().getLong("worker.snapshot-interval-seconds", 300L));
        long intervalTicks = intervalSeconds * 20L;
        snapshotTask = Bukkit.getScheduler().runTaskTimerAsynchronously(
            plugin,
            this::sendSnapshot,
            20L * 10L,
            intervalTicks
        );
        connect();
    }

    public void stop() {
        stopping = true;
        if (snapshotTask != null) {
            snapshotTask.cancel();
            snapshotTask = null;
        }
        WebSocket current = socket;
        socket = null;
        if (current != null) {
            try {
                current.sendClose(WebSocket.NORMAL_CLOSURE, "plugin stopping");
            } catch (Exception ignored) {
            }
        }
    }

    public boolean isConnected() {
        WebSocket current = socket;
        return current != null && current.isOutputClosed() == false;
    }

    public String issuePairingCode() {
        if (!isConnected()) return null;
        
        // Generate a 20-character secure string matching the pattern:
        // /^(?=.{16,48}$)(?=.*[A-Z])(?=.*[a-z])(?=.*[0-9])(?=.*[^A-Za-z0-9])[\x21-\x7E]+$/
        String charsUpper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
        String charsLower = "abcdefghijklmnopqrstuvwxyz";
        String charsDigit = "0123456789";
        String charsSymbol = "!@#$%^&*()-_+=<>?";
        String allChars = charsUpper + charsLower + charsDigit + charsSymbol;
        
        StringBuilder codeBuilder = new StringBuilder();
        codeBuilder.append(charsUpper.charAt(ThreadLocalRandom.current().nextInt(charsUpper.length())));
        codeBuilder.append(charsLower.charAt(ThreadLocalRandom.current().nextInt(charsLower.length())));
        codeBuilder.append(charsDigit.charAt(ThreadLocalRandom.current().nextInt(charsDigit.length())));
        codeBuilder.append(charsSymbol.charAt(ThreadLocalRandom.current().nextInt(charsSymbol.length())));
        
        for (int i = 0; i < 16; i++) {
            codeBuilder.append(allChars.charAt(ThreadLocalRandom.current().nextInt(allChars.length())));
        }
        
        // Shuffle the characters
        char[] codeArray = codeBuilder.toString().toCharArray();
        for (int i = codeArray.length - 1; i > 0; i--) {
            int index = ThreadLocalRandom.current().nextInt(i + 1);
            char a = codeArray[index];
            codeArray[index] = codeArray[i];
            codeArray[i] = a;
        }
        String code = new String(codeArray);
        
        pendingPairingCode = code;
        pendingPairingExpiresAt = System.currentTimeMillis() + 120_000L;

        JsonObject message = envelope("pairing.created");
        message.addProperty("code", code);
        message.addProperty("expires_at", Instant.ofEpochMilli(pendingPairingExpiresAt).toString());
        send(message);
        return code;
    }

    private void connect() {
        if (stopping) return;
        String configuredUrl = "wss://crafterslogin.ripdeath56.workers.dev/ws?role=plugin&server_id=crafterslogin-server";
        String secret = "CL-plugin-relay-7f4b2a9e6d1c8f3a0b5e2d9c6a1f4e8b";

        URI uri;
        try {
            uri = URI.create(configuredUrl);
        } catch (Exception ex) {
            plugin.getLogger().log(Level.WARNING, "[Worker] Invalid worker.url", ex);
            scheduleReconnect();
            return;
        }

        httpClient.newWebSocketBuilder()
            .header("Authorization", "Bearer " + secret)
            .buildAsync(uri, new Listener())
            .whenComplete((connected, error) -> {
                if (error != null) {
                    plugin.getLogger().warning("[Worker] Connection failed: " + error.getMessage());
                    scheduleReconnect();
                } else {
                    socket = connected;
                }
            });
    }

    private void scheduleReconnect() {
        if (stopping || !reconnectScheduled.compareAndSet(false, true)) return;
        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            reconnectScheduled.set(false);
            connect();
        }, 20L * 30L);
    }

    private JsonObject envelope(String type) {
        JsonObject message = new JsonObject();
        message.addProperty("type", type);
        message.addProperty("protocol_version", PROTOCOL_VERSION);
        message.addProperty("server_id", plugin.getConfig().getString("worker.server-id", "default-server"));
        message.addProperty("generated_at", Instant.now().toString());
        return message;
    }

    private void send(JsonObject message) {
        WebSocket current = socket;
        if (current == null || current.isOutputClosed()) return;
        current.sendText(gson.toJson(message), true);
    }

    private void sendSnapshot() {
        if (!isConnected()) return;
        try {
            List<PlayerAccount> accounts = plugin.getDatabase().getAllAccounts();
            JsonObject snapshot = envelope("snapshot");
            snapshot.addProperty("sequence", sequence.incrementAndGet());

            JsonArray players = new JsonArray();
            for (PlayerAccount account : accounts) {
                players.add(toPlayerJson(account));
            }
            snapshot.add("players", players);
            snapshot.add("servers", buildServerArray());
            send(snapshot);
        } catch (SQLException ex) {
            plugin.getLogger().log(Level.WARNING, "[Worker] Failed to build account snapshot", ex);
        } catch (RuntimeException ex) {
            plugin.getLogger().log(Level.WARNING, "[Worker] Failed to send account snapshot", ex);
        }
    }

    private JsonObject toPlayerJson(PlayerAccount account) {
        UUID uuid = account.getEffectiveUuid() != null
            ? account.getEffectiveUuid()
            : account.getOfflineUuid();
        Player online = uuid == null ? null : Bukkit.getPlayer(uuid);
        String ip = account.getLastIp();
        if (online != null && online.getAddress() != null && online.getAddress().getAddress() != null) {
            ip = online.getAddress().getAddress().getHostAddress();
        }

        JsonObject player = new JsonObject();
        player.addProperty("id", String.valueOf(account.getId()));
        player.addProperty("name", account.getUsername());
        player.addProperty("uuid", uuid == null ? "" : uuid.toString());
        player.addProperty("is_premium", account.isPremium());
        player.addProperty("is_online", online != null && online.isOnline());
        player.addProperty("is_authenticated", online != null
            ? plugin.isPlayerAuthenticated(online)
            : (uuid != null && plugin.getNetworkSessionManager() != null
                && plugin.getNetworkSessionManager().isAuthenticated(uuid)));
        player.addProperty("login_method", account.isPremium() ? "Microsoft" : "Offline");
        player.addProperty("last_seen", isoOrNull(account.getLastSeen()));
        player.addProperty("created_date", isoOrNull(account.getRegistrationDate()));
        player.addProperty("ip_address", ip == null ? "" : ip);
        JsonArray history = new JsonArray();
        Set<String> addresses = new LinkedHashSet<>();
        if (ip != null && !ip.isBlank()) addresses.add(ip);
        if (account.getRegistrationIp() != null && !account.getRegistrationIp().isBlank()) {
            addresses.add(account.getRegistrationIp());
        }
        addresses.forEach(history::add);
        player.add("ip_history", history);
        player.addProperty("total_logins", account.getTotalLogins());

        if (uuid != null) {
            Optional<SessionData> session = plugin.getSessionManager().getSession(uuid);
            session.ifPresent(value -> player.addProperty("session_expires_at", isoOrNull(value.getExpiresAt())));
        }
        return player;
    }

    private JsonArray buildServerArray() {
        JsonArray servers = new JsonArray();
        JsonObject server = new JsonObject();
        String serverId = plugin.getConfig().getString("worker.server-id", "default-server");
        server.addProperty("id", serverId);
        server.addProperty("name", Bukkit.getServer().getName());
        server.addProperty("status", "online");
        server.addProperty("player_count", Bukkit.getOnlinePlayers().size());
        server.addProperty("max_players", Bukkit.getMaxPlayers());
        server.addProperty("last_seen", Instant.now().toString());
        servers.add(server);
        return servers;
    }

    private String isoOrNull(long epochMillis) {
        return epochMillis <= 0 ? null : Instant.ofEpochMilli(epochMillis).toString();
    }

    private void handleMessage(String raw) {
        JsonObject message;
        try {
            message = JsonParser.parseString(raw).getAsJsonObject();
        } catch (Exception ex) {
            plugin.getLogger().warning("[Worker] Ignoring invalid JSON message.");
            return;
        }

        String type = message.has("type") ? message.get("type").getAsString() : "";
        switch (type) {
            case "connection.ready" -> sendSnapshot();
            case "pairing.confirm" -> confirmPairing(message);
            case "command.force_close_session" -> handleForceClose(message);
            case "heartbeat" -> {
                JsonObject ack = envelope("heartbeat");
                ack.addProperty("sequence", sequence.incrementAndGet());
                send(ack);
            }
            default -> plugin.getLogger().fine("[Worker] Ignored message type: " + type);
        }
    }

    private void confirmPairing(JsonObject message) {
        String code = message.has("code") ? message.get("code").getAsString() : "";
        if (pendingPairingCode == null || !pendingPairingCode.equals(code)
            || System.currentTimeMillis() > pendingPairingExpiresAt) {
            JsonObject rejected = envelope("pairing.rejected");
            rejected.addProperty("code", code);
            rejected.addProperty("message", "The pairing code is invalid or expired.");
            send(rejected);
            return;
        }
        pendingPairingCode = null;
        pendingPairingExpiresAt = 0L;
        JsonObject accepted = envelope("pairing.accepted");
        accepted.addProperty("code", code);
        send(accepted);
    }

    private void handleForceClose(JsonObject message) {
        String requestId = text(message, "request_id");
        String username = text(message, "username");
        String expectedIp = text(message, "ip_address");
        UUID uuid;
        try {
            uuid = UUID.fromString(text(message, "uuid"));
        } catch (Exception ex) {
            sendResult(requestId, "rejected", "invalid_uuid", "The requested UUID is invalid.");
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOptional = plugin.getDatabase().getAccountByUuid(uuid);
                if (accountOptional.isEmpty() && username != null) {
                    accountOptional = plugin.getDatabase().getAccountByUsername(username);
                }
                if (accountOptional.isEmpty()) {
                    sendResult(requestId, "not_found", "player_not_found", "The player account was not found.");
                    return;
                }

                PlayerAccount account = accountOptional.get();
                if (username == null || !account.getUsername().equalsIgnoreCase(username)) {
                    sendResult(requestId, "rejected", "identity_mismatch", "The player identity does not match the account.");
                    return;
                }

                Player online = Bukkit.getPlayer(uuid);
                String actualIp = online != null && online.getAddress() != null && online.getAddress().getAddress() != null
                    ? online.getAddress().getAddress().getHostAddress()
                    : account.getLastIp();
                if (expectedIp == null || actualIp == null || !expectedIp.equals(actualIp)) {
                    sendResult(requestId, "rejected", "stale_target", "The IP address no longer matches the current account state.");
                    return;
                }

                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.getSessionManager().removeSession(uuid);
                    if (plugin.getNetworkSessionManager() != null) {
                        plugin.getNetworkSessionManager().invalidateSession(uuid);
                    }
                    plugin.removeAuthenticated(uuid);
                    plugin.clearPremiumAuthentication(uuid);
                    plugin.clearPremiumAuthenticationByName(account.getUsername());
                    if (online != null && online.isOnline() && plugin.getProxyMessagingManager() != null) {
                        plugin.getProxyMessagingManager().sendSessionClear(online);
                    }
                    sendResult(requestId, "completed", "session_closed", "The player session was closed.");
                });
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.WARNING, "[Worker] Failed to close remote session", ex);
                sendResult(requestId, "rejected", "database_error", "The server could not close the session.");
            }
        });
    }

    private String text(JsonObject object, String name) {
        return object.has(name) && !object.get(name).isJsonNull() ? object.get(name).getAsString() : null;
    }

    private void sendResult(String requestId, String status, String code, String message) {
        JsonObject result = envelope("command.result");
        if (requestId != null) result.addProperty("request_id", requestId);
        result.addProperty("status", status);
        result.addProperty("code", code);
        result.addProperty("message", message);
        send(result);
    }

    private final class Listener implements WebSocket.Listener {
        @Override
        public void onOpen(WebSocket webSocket) {
            socket = webSocket;
            plugin.getLogger().info("[Worker] Connected to " + plugin.getConfig().getString("worker.url"));
            webSocket.request(1);
            sendSnapshot();
        }

        @Override
        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
            partialMessage += data;
            if (last) {
                String message = partialMessage;
                partialMessage = "";
                handleMessage(message);
            }
            webSocket.request(1);
            return null;
        }

        @Override
        public void onError(WebSocket webSocket, Throwable error) {
            plugin.getLogger().log(Level.WARNING, "[Worker] WebSocket error", error);
        }

        @Override
        public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
            if (socket == webSocket) socket = null;
            if (!stopping) {
                plugin.getLogger().warning("[Worker] Connection closed (" + statusCode + "): " + reason);
                scheduleReconnect();
            }
            return null;
        }
    }
}
