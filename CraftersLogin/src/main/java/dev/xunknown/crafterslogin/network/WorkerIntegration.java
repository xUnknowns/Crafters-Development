package dev.xunknown.crafterslogin.network;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.logging.Level;

public class WorkerIntegration implements WebSocket.Listener {

    private final CraftersLogin plugin;
    private final Gson gson;
    private final String workerUrl = "wss://crafterslogin.ripdeath56.workers.dev/ws?role=plugin&server_id=crafterslogin-server";
    private final String pluginSecret = "CL-plugin-relay-7f4b2a9e6d1c8f3a0b5e2d9c6a1f4e8b";
    
    private WebSocket webSocket;
    private final HttpClient httpClient;

    public WorkerIntegration(CraftersLogin plugin) {
        this.plugin = plugin;
        this.gson = new Gson();
        this.httpClient = HttpClient.newHttpClient();
    }

    public void connect() {
        try {
            CompletableFuture<WebSocket> wsFuture = httpClient.newWebSocketBuilder()
                    .header("Authorization", "Bearer " + pluginSecret)
                    .buildAsync(URI.create(workerUrl), this);

            this.webSocket = wsFuture.join();
            plugin.getLogger().info("[WorkerIntegration] Connected to Cloudflare Worker successfully.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "[WorkerIntegration] Failed to connect to Worker", e);
        }
    }

    public void disconnect() {
        if (webSocket != null) {
            webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Plugin shutting down").join();
        }
    }

    public void sendMessage(JsonObject message) {
        if (webSocket != null) {
            webSocket.sendText(gson.toJson(message), true);
        }
    }

    public void createPairingCode(String code) {
        JsonObject msg = new JsonObject();
        msg.addProperty("type", "pairing.created");
        msg.addProperty("code", code);
        sendMessage(msg);
    }

    @Override
    public void onOpen(WebSocket webSocket) {
        WebSocket.Listener.super.onOpen(webSocket);
    }

    @Override
    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
        try {
            JsonObject obj = gson.fromJson(data.toString(), JsonObject.class);
            String type = obj.has("type") ? obj.get("type").getAsString() : "";
            
            if ("pairing.confirm".equals(type)) {
                String code = obj.has("code") ? obj.get("code").getAsString() : "";
                String deviceId = obj.has("device_id") ? obj.get("device_id").getAsString() : "";
                
                JsonObject acceptMsg = new JsonObject();
                acceptMsg.addProperty("type", "pairing.accepted");
                acceptMsg.addProperty("code", code);
                acceptMsg.addProperty("device_id", deviceId);
                sendMessage(acceptMsg);
                
                plugin.getLogger().info("[WorkerIntegration] Auto-accepted pairing request for device: " + deviceId);
            }
        } catch (Exception e) {
            plugin.getLogger().log(Level.WARNING, "Error parsing websocket message", e);
        }
        
        webSocket.request(1);
        return null;
    }

    @Override
    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
        plugin.getLogger().info("[WorkerIntegration] WebSocket closed: " + reason);
        return null;
    }

    @Override
    public void onError(WebSocket webSocket, Throwable error) {
        plugin.getLogger().log(Level.SEVERE, "[WorkerIntegration] WebSocket error", error);
    }
}
