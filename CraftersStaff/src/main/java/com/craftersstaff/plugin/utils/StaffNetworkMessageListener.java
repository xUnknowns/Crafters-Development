package com.craftersstaff.plugin.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.RecordsWire;
import com.craftersstaff.proxy.shared.StaffCommands;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.*;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class StaffNetworkMessageListener implements PluginMessageListener {
    public static final String CHANNEL = "craftersstaff:main";
    private static final int MAX_PLUGIN_MESSAGE_BYTES = 30_000;
    private static final String STAFF_COUNT_RESPONSE = "STAFF_COUNT_RESPONSE";
    private static final String STAFF_CHAT = "STAFF_CHAT";
    private static final String STAFF_BROADCAST = "STAFF_BROADCAST";
    private static final String STAFF_MODE_REQUEST = "STAFF_MODE_REQUEST";
    private static final String STAFF_MODE_RESPONSE = "STAFF_MODE_RESPONSE";
    private static final String STAFF_MODE_UPDATE = "STAFF_MODE_UPDATE";
    private static final String WEB_DATA_REQUEST = "WEB_DATA_REQUEST";
    private static final String WEB_DATA_RESPONSE = "WEB_DATA_RESPONSE";
    private static final String CONSOLE_COMMAND = "CONSOLE_COMMAND";
    private static final String CONSOLE_RESPONSE = "CONSOLE_RESPONSE";
    private static final String PROXY_HELLO = "PROXY_HELLO";
    private static final String NETWORK_MESSAGE = "NETWORK_MESSAGE";
    private static final String PERSISTENCE_SAVE = "PERSISTENCE_SAVE";
    private static final String PERSISTENCE_RESTORE = "PERSISTENCE_RESTORE";
    private static final String PERSISTENCE_RESPONSE = "PERSISTENCE_RESPONSE";
    private static final String COMMAND_REQUEST = "COMMAND_REQUEST";

    private final CraftersStaffPlugin plugin;
    private final Set<UUID> pendingModeRequests = ConcurrentHashMap.newKeySet();
    private volatile boolean heardProxy = false;

    public StaffNetworkMessageListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    public boolean hasHeardProxy() {
        return heardProxy;
    }

    public void sendStaffChat(Player player, String message) {
        if (player == null || message == null || message.isEmpty() || !canSendProxyMessage()) return;
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(STAFF_CHAT);
            out.writeUTF(getServerName());
            out.writeUTF(player.getUniqueId().toString());
            out.writeUTF(player.getName());
            out.writeUTF(message);
            transmit(byteOut.toByteArray());
        } catch (IOException ignored) {
        }
    }

    public void sendStaffBroadcast(String permission, String message, boolean includeConsole) {
        if (message == null || message.isEmpty() || !canSendProxyMessage()) return;
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(STAFF_BROADCAST);
            out.writeUTF(getServerName());
            out.writeUTF(permission == null ? "" : permission);
            out.writeUTF(message);
            out.writeBoolean(includeConsole);
            transmit(byteOut.toByteArray());
        } catch (IOException ignored) {
        }
    }

    public void sendStaffModeUpdate(Player player, boolean active) {
        if (player == null || !canSendProxyMessage()) return;
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(STAFF_MODE_UPDATE);
            out.writeUTF(getServerName());
            out.writeUTF(player.getUniqueId().toString());
            out.writeUTF(player.getName());
            out.writeBoolean(active);
            out.writeBoolean(plugin.getStaffManager().isVanished(player));
            out.writeBoolean(plugin.getStaffManager().isFrozen(player));
            out.writeUTF(getServerName());
            transmit(byteOut.toByteArray());
        } catch (IOException ignored) {
        }
    }

    public void requestStaffMode(Player player) {
        if (player == null || !canSendProxyMessage()) return;
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(STAFF_MODE_REQUEST);
            out.writeUTF(getServerName());
            out.writeUTF(player.getUniqueId().toString());
            pendingModeRequests.add(player.getUniqueId());
            transmit(byteOut.toByteArray());
        } catch (IOException ignored) {
        }
    }

    private String getServerName() {
        String name = plugin.getConfigManager().getConfig("config").getString("settings.server-name", Bukkit.getServer().getName());
        return name == null || name.isEmpty() ? Bukkit.getServer().getName() : name;
    }

    private boolean canSendProxyMessage() {
        return plugin.getStaffGate() != null
                && (EnvironmentDetector.isProxyDetected()
                || plugin.getEnvironmentType() == EnvironmentType.PROXY_BACKEND);
    }

    private void transmit(byte[] payload) {
        if (!canSendProxyMessage() || payload == null || payload.length == 0) {
            return;
        }
        if (payload.length > MAX_PLUGIN_MESSAGE_BYTES) {
            ConsoleUtil.warn(plugin, "Network payload exceeds " + MAX_PLUGIN_MESSAGE_BYTES + " bytes (" + payload.length + "); dropped safely.");
            return;
        }
        Player carrier = Bukkit.getOnlinePlayers().stream().findFirst().orElse(null);
        if (carrier == null) {
            ConsoleUtil.debug(plugin, "Network message deferred: no online player carrier currently connected.");
            return;
        }
        carrier.sendPluginMessage(plugin, CHANNEL, payload);
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!CHANNEL.equals(channel) || message == null || message.length == 0) {
            return;
        }
        if (message.length > MAX_PLUGIN_MESSAGE_BYTES) {
            ConsoleUtil.warn(plugin, "Rejected oversized incoming proxy message (" + message.length + " bytes).");
            return;
        }
        if (plugin.getStaffGate() == null) {
            return;
        }
        heardProxy = true;
        plugin.onProxyHandshakeConfirmed();

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String subChannel = in.readUTF();
            switch (subChannel) {
                case STAFF_COUNT_RESPONSE:
                    handleStaffCountResponse(in);
                    break;
                case STAFF_CHAT:
                    handleStaffChat(in);
                    break;
                case STAFF_BROADCAST:
                    handleStaffBroadcast(in);
                    break;
                case STAFF_MODE_RESPONSE:
                    handleStaffModeResponse(in);
                    break;
                case STAFF_MODE_REQUEST:
                    handleStaffModeRequest(player, in);
                    break;
                case STAFF_MODE_UPDATE:
                    handleStaffModeUpdate(in);
                    break;
                case PROXY_HELLO:
                    handleProxyHello(in);
                    break;
                case WEB_DATA_REQUEST:
                    handleWebDataRequest(in);
                    break;
                case WEB_DATA_RESPONSE:
                    handleWebDataResponse(in);
                    break;
                case CONSOLE_COMMAND:
                    handleConsoleCommand(in);
                    break;
                case CONSOLE_RESPONSE:
                    handleConsoleResponse(in);
                    break;
                case NETWORK_MESSAGE:
                    handleNetworkMessage(in);
                    break;
                case PERSISTENCE_SAVE:
                    handlePersistenceSave(in);
                    break;
                case PERSISTENCE_RESTORE:
                    handlePersistenceRestore(in);
                    break;
                case PERSISTENCE_RESPONSE:
                    handlePersistenceResponse(in);
                    break;
                case COMMAND_REQUEST:
                    handleCommandRequest(in);
                    break;
                default:
                    break;
            }
        } catch (Exception ignored) {
        }
    }

    private void handleStaffCountResponse(DataInputStream in) throws IOException {
        String serverName = in.readUTF();
        int serverCount = in.readInt();
        int proxyCount = in.readInt();
        plugin.handleStaffCountResponse(serverName, serverCount, proxyCount);
    }

    private void handleStaffChat(DataInputStream in) throws IOException {
        String originServer = in.readUTF();
        in.readUTF();
        String playerName = in.readUTF();
        String message = in.readUTF();

        String localServer = getServerName();
        if (localServer.equalsIgnoreCase(originServer)) {
            return;
        }
        plugin.getStaffManager().relayStaffChat(playerName, message, originServer);
    }

    private void handleStaffBroadcast(DataInputStream in) throws IOException {
        String originServer = in.readUTF();
        String permission = in.readUTF();
        String message = in.readUTF();
        boolean includeConsole = in.readBoolean();

        if (getServerName().equalsIgnoreCase(originServer)) {
            return;
        }

        plugin.broadcastStaffMessage(permission, message, includeConsole);
    }

    private void handleStaffModeResponse(DataInputStream in) throws IOException {
        String serverName = in.readUTF();
        UUID target = UUID.fromString(in.readUTF());
        boolean staffMode = in.readBoolean();
        boolean vanish = in.readBoolean();
        boolean freeze = in.readBoolean();
        pendingModeRequests.remove(target);
        Player player = Bukkit.getPlayer(target);
        if (player != null && player.isOnline()) {
            plugin.getStaffManager().applyRemoteStaffState(player, staffMode, vanish, freeze, serverName);
        }
    }

    private void handleStaffModeRequest(Player carrier, DataInputStream in) throws IOException {
        if (carrier == null || !carrier.isOnline()) {
            return;
        }
        String originServer = in.readUTF();
        UUID target = UUID.fromString(in.readUTF());

        RecordsClient client = plugin.getRecords();
        if (client == null || !client.isReady()) {
            replyStaffMode(carrier, originServer, target, null);
            return;
        }

        // The read is a database round trip, so the answer is sent once it lands instead of
        // blocking the thread that delivered the plugin message.
        client.loadState(target).whenComplete((state, failure) ->
                Bukkit.getScheduler().runTask(plugin, () ->
                        replyStaffMode(carrier, originServer, target,
                                failure == null ? state : null)));
    }

    private void replyStaffMode(Player carrier, String originServer, UUID target,
                                RecordsWire.PlayerState state) {
        if (carrier == null || !carrier.isOnline()) {
            return;
        }
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF(STAFF_MODE_RESPONSE);
            out.writeUTF(originServer);
            out.writeUTF(target.toString());
            if (state != null && state.found()) {
                out.writeBoolean(state.staff());
                out.writeBoolean(state.vanish());
                out.writeBoolean(state.freeze());
                out.writeUTF(state.server());
            } else {
                out.writeBoolean(false);
                out.writeBoolean(false);
                out.writeBoolean(false);
                out.writeUTF("");
            }
            carrier.sendPluginMessage(plugin, CHANNEL, byteOut.toByteArray());
        } catch (IOException ignored) {
        }
    }

    private void handleStaffModeUpdate(DataInputStream in) throws IOException {
        in.readUTF();
        UUID target = UUID.fromString(in.readUTF());
        in.readUTF();
        boolean active = in.readBoolean();
        boolean vanish = in.readBoolean();
        boolean freeze = in.readBoolean();
        String originServer = in.readUTF();
        RecordsClient client = plugin.getRecords();
        if (client != null) {
            client.saveState(target, active, vanish, freeze, originServer)
                    .exceptionally(failure -> null);
        }
    }

    private void handleProxyHello(DataInputStream in) throws IOException {
        String proxyName = in.readUTF();
        String proxyVersion = in.readUTF();
        EnvironmentDetector.setProxyDetected(true);
        ConsoleUtil.info(plugin, "[Network] Connected to proxy: " + proxyName + " v" + proxyVersion);
        ConsoleUtil.info(plugin, "[Network] Switched to PROXY_BACKEND mode");

        // Responder con informaciÃ³n de este backend
        sendBackendHello();
    }

    private void sendBackendHello() {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {
            out.writeUTF("BACKEND_HELLO");
            out.writeUTF(getServerName());
            out.writeUTF(PluginInfo.version(plugin));
            transmit(byteOut.toByteArray());
        } catch (IOException ignored) {}
    }

    private void handleWebDataRequest(DataInputStream in) throws IOException {
        in.readUTF(); // requestId
        in.readUTF(); // serverName
        // Web data feature removed due to limitations.
    }

    private void handleWebDataResponse(DataInputStream in) throws IOException {
        in.readUTF(); // jsonData
        // Los datos ya fueron procesados por el proxy
        // Este mensaje es principalmente para confirmaciÃ³n
        if (plugin.getConfig().getBoolean("settings.debug", false)) {
            ConsoleUtil.debug(plugin, "[Network] Received web data response from proxy");
        }
    }

    private void handleConsoleCommand(DataInputStream in) throws IOException {
        String command = in.readUTF();
        String sender = in.readUTF();

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            ConsoleUtil.info(plugin, "[WebConsole] Executing command from " + sender + ": " + command);
            plugin.getServer().dispatchCommand(plugin.getServer().getConsoleSender(), command);
        });
    }

    private void handleConsoleResponse(DataInputStream in) throws IOException {
        String command = in.readUTF();
        in.readUTF(); // sender
        boolean success = in.readBoolean();

        if (plugin.getConfig().getBoolean("settings.debug", false)) {
            ConsoleUtil.debug(plugin, "[WebConsole] Command response: " + command + " = " + success);
        }
    }

    private void handleNetworkMessage(DataInputStream in) throws IOException {
        String messageType = in.readUTF();
        String formattedMessage = in.readUTF();
        int placeholderCount = in.readInt();

        java.util.Map<String, String> placeholders = new java.util.HashMap<>();
        for (int i = 0; i < placeholderCount; i++) {
            String key = in.readUTF();
            String value = in.readUTF();
            placeholders.put(key, value);
        }

        // Broadcast to local staff
        plugin.broadcastStaffMessage("craftersstaff.use", formattedMessage, false);

        if (plugin.getConfig().getBoolean("settings.debug", false)) {
            ConsoleUtil.debug(plugin, "[Network] Received " + messageType + " from proxy");
        }
    }

    /**
     * Runs a command forwarded by the proxy.
     *
     * <p>When the proxy owns the catalogue, the staff member may be standing on a different backend
     * than the target, so the command is replayed on the executor when it is local and on the
     * console otherwise. Only names from the satellite catalogue are accepted: the channel is an
     * internal bridge, not a remote console.</p>
     */
    private void handleCommandRequest(DataInputStream in) throws IOException {
        String executorId = in.readUTF();
        String executorName = in.readUTF();
        String line = in.readUTF();

        if (!isStaffCommand(line)) {
            ConsoleUtil.info(plugin, "[Network] Refused command from proxy: " + line);
            return;
        }

        plugin.getServer().getScheduler().runTask(plugin, () -> {
            Player executor = null;
            if (!executorId.isEmpty()) {
                try {
                    executor = Bukkit.getPlayer(UUID.fromString(executorId));
                } catch (IllegalArgumentException ignored) {
                    executor = null;
                }
            }
            if (executor != null && executor.isOnline()) {
                executor.performCommand(line);
                return;
            }
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
            ConsoleUtil.info(plugin, "[Network] Ran /" + line + " on behalf of " + executorName);
        });
    }

    private static boolean isStaffCommand(String line) {
        if (line.isEmpty()) {
            return false;
        }
        int space = line.indexOf(' ');
        String name = (space < 0 ? line : line.substring(0, space)).toLowerCase(Locale.ROOT);
        for (StaffCommands.Definition definition : StaffCommands.ALL) {
            if (definition.name().equals(name)) {
                return true;
            }
            for (String alias : definition.aliases()) {
                if (alias.equals(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void handlePersistenceSave(DataInputStream in) throws IOException {
        String playerId = in.readUTF();
        String playerName = in.readUTF();
        boolean staffMode = in.readBoolean();
        boolean vanish = in.readBoolean();
        boolean freeze = in.readBoolean();
        String originServer = in.readUTF();

        // In proxy mode, save to proxy database
        // In backend mode, forward to proxy
        if (EnvironmentDetector.getCurrentType() == EnvironmentType.PROXY) {
            // Proxy handles the save
            saveToProxyDatabase(playerId, playerName, staffMode, vanish, freeze, originServer);
        } else {
            // Forward to proxy
            forwardPersistenceMessage("PERSISTENCE_SAVE", playerId, staffMode, vanish, freeze);
        }
    }

    private void handlePersistenceRestore(DataInputStream in) throws IOException {
        String playerId = in.readUTF();
        String originServer = in.readUTF();

        if (EnvironmentDetector.getCurrentType() == EnvironmentType.PROXY) {
            // Proxy loads from database and sends response
            loadFromProxyDatabaseAndSend(playerId, originServer);
        }
    }

    private void handlePersistenceResponse(DataInputStream in) throws IOException {
        String playerIdStr = in.readUTF();
        boolean hasState = in.readBoolean();

        if (hasState) {
            boolean staffMode = in.readBoolean();
            boolean vanish = in.readBoolean();
            in.readBoolean(); // freeze

            java.util.UUID playerId = java.util.UUID.fromString(playerIdStr);
            org.bukkit.entity.Player player = plugin.getServer().getPlayer(playerId);

            if (player != null && player.isOnline() && plugin.getStaffManager() != null) {
                // Apply staff state
                if (staffMode) {
                    plugin.getStaffManager().enableStaffMode(player);
                }
                if (vanish) {
                    plugin.getStaffManager().setVanished(player, true, false);
                }
            }
        }
    }

    private void saveToProxyDatabase(String playerId, String playerName, boolean staffMode, boolean vanish, boolean freeze, String originServer) {
        // Proxy implementation would save to its database here
        // This is a placeholder for the actual database implementation
        if (plugin.getConfig().getBoolean("settings.debug", false)) {
            ConsoleUtil.debug(plugin, "[Persistence] Proxy saved state for " + playerName + " from " + originServer);
        }
    }

    private void loadFromProxyDatabaseAndSend(String playerId, String targetServer) {
        // Proxy would load from database and send response
        // This is a placeholder for the actual implementation
    }

    private void forwardPersistenceMessage(String type, String playerId, boolean staffMode, boolean vanish, boolean freeze) {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {

            out.writeUTF(type);
            out.writeUTF(playerId);
            out.writeBoolean(staffMode);
            out.writeBoolean(vanish);
            out.writeBoolean(freeze);
            out.writeUTF(getServerName());

            transmit(byteOut.toByteArray());

        } catch (IOException e) {
            ConsoleUtil.error(plugin, "[Persistence] Failed to forward message: " + e.getMessage());
        }
    }
}
