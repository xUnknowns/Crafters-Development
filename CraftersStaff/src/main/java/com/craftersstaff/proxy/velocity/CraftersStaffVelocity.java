package com.craftersstaff.proxy.velocity;

import com.craftersstaff.proxy.shared.ProxyCommandBridge;
import com.craftersstaff.proxy.shared.StaffStateManager;
import com.google.inject.Inject;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.MinecraftChannelIdentifier;
import com.velocitypowered.api.proxy.server.RegisteredServer;
import org.slf4j.Logger;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * CraftersStaff Velocity Proxy Bridge
 * This class is only loaded when running on Velocity
 */
@Plugin(
    id = "craftersstaff",
    name = "CraftersStaff-Proxy",
    version = "3.6",
    description = "CraftersStaff Proxy Bridge for Velocity - Crafters Development intellectual property",
    authors = {"Crafters Development"},
    dependencies = {@com.velocitypowered.api.plugin.Dependency(id = "craftersgate", optional = false)}
)
public class CraftersStaffVelocity {

    /** Same prefix on every proxy line, so the bridge is easy to grep in a shared log. */
    private static final String PREFIX = "[CraftersStaff] ";
    private static final int MAX_MESSAGE_BYTES = 30_000;

    private static final MinecraftChannelIdentifier CHANNEL =
            MinecraftChannelIdentifier.create("craftersstaff", "main");

    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;
    private final StaffStateManager stateManager = new StaffStateManager();
    private Map<String, Object> config;
    private com.velocitypowered.api.scheduler.ScheduledTask telemetryTask;
    private boolean gateVerified;

    @Inject
    public CraftersStaffVelocity(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        loadConfig();
        if (!verifyGateBridge()) {
            logger.error(PREFIX + "[x] CraftersStaff proxy bridge will stay inactive because CraftersGate is missing or incompatible.");
            return;
        }
        server.getChannelRegistrar().register(CHANNEL);

        // The proxy owns the network, so it is the only place that can offer every player of every
        // backend in tab completion. Execution still happens on the backend that owns the world.
        VelocityCommands.register(server, this,
                new ProxyCommandBridge(new VelocityNetwork(server, logger, CHANNEL)));

        reportGateTelemetry(true);
        telemetryTask = server.getScheduler()
                .buildTask(this, () -> reportGateTelemetry(true))
                .delay(Duration.ofMinutes(5))
                .repeat(Duration.ofMinutes(5))
                .schedule();

        logger.info(PREFIX + "Proxy bridge online on Velocity (CraftersGate handshake verified, protocol v"
                + com.craftersgate.api.GateVersions.PROTOCOL_VERSION + ").");
        logger.info(PREFIX + "Storage   " + getConfigString("storage.type", "LOCAL")
                + " | State sync   " + (stateManager.isSyncEnabled() ? "on" : "off"));
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        if (gateVerified) {
            reportGateTelemetry(false);
        }
        server.getChannelRegistrar().unregister(CHANNEL);
        logger.info(PREFIX + "Proxy bridge offline, the staff channel was released.");
    }

    private boolean verifyGateBridge() {
        var gateOpt = server.getPluginManager().getPlugin("craftersgate");
        if (gateOpt.isEmpty() || gateOpt.get().getInstance().isEmpty()) {
            logger.error(PREFIX + "[x] CraftersGate is required on Velocity to run CraftersStaff.");
            return false;
        }
        try {
            Object gateInstance = gateOpt.get().getInstance().get();
            Class<?> nativeGate = Class.forName(
                    "com.craftersgate.plugin.natives.NativeGate",
                    true,
                    gateInstance.getClass().getClassLoader());
            boolean loaded = (Boolean) nativeGate.getMethod("isLoaded").invoke(null);
            if (!loaded) {
                logger.error(PREFIX + "[x] CraftersGate native core is offline. Check CraftersGate logs.");
                return false;
            }
            int remoteProtocol = (Integer) nativeGate.getMethod("protocolVersion").invoke(null);
            if (remoteProtocol != com.craftersgate.api.GateVersions.PROTOCOL_VERSION) {
                logger.error(PREFIX + "[x] Protocol mismatch with CraftersGate: expected v"
                        + com.craftersgate.api.GateVersions.PROTOCOL_VERSION + ", found v" + remoteProtocol + ".");
                return false;
            }
            gateVerified = true;
            return true;
        } catch (Throwable failure) {
            logger.error(PREFIX + "[x] Could not verify CraftersGate API/protocol: " + failure.getMessage());
            return false;
        }
    }

    private void reportGateTelemetry(boolean active) {
        try {
            var gateOpt = server.getPluginManager().getPlugin("craftersgate");
            if (gateOpt.isEmpty()) {
                return;
            }
            Object gateInstance = gateOpt.get().getInstance().orElse(null);
            if (gateInstance == null) {
                return;
            }
            boolean enabled = active && getConfigBool("telemetry.enabled", true);
            Class<?> nativeGate = Class.forName(
                    "com.craftersgate.plugin.natives.NativeGate",
                    true,
                    gateInstance.getClass().getClassLoader());
            boolean loaded = (Boolean) nativeGate.getMethod("isLoaded").invoke(null);
            if (!loaded) {
                return;
            }
            nativeGate.getMethod("reportPluginTelemetry", String.class, boolean.class, boolean.class, String.class)
                    .invoke(null, "CraftersStaff", true, enabled, "3.6");
        } catch (Throwable ignored) {
        }
    }

    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        if (!event.getIdentifier().equals(CHANNEL)) return;
        if (!(event.getSource() instanceof ServerConnection)) return;
        if (event.getData() == null || event.getData().length == 0) return;
        if (event.getData().length > MAX_MESSAGE_BYTES) {
            logger.warn(PREFIX + "Rejected oversized frame on craftersstaff:main (" + event.getData().length + " bytes).");
            event.setResult(PluginMessageEvent.ForwardResult.handled());
            return;
        }

        ServerConnection origin = (ServerConnection) event.getSource();
        String originServerName = origin.getServerInfo().getName();

        // Parse and store state if it's a STAFF_MODE_UPDATE
        String subChannel = stateManager.handleIncomingMessage(event.getData());

        if (subChannel.equals(StaffStateManager.getStaffCountRequest())) {
            try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(event.getData()))) {
                in.readUTF(); // Skip subChannel
                String originServer = in.readUTF();
                String targetServer = in.readUTF();

                int proxyCount = 0;
                int targetCount = 0;

                for (com.craftersstaff.proxy.shared.StaffState state : stateManager.getAllStates().values()) {
                    if (state.isStaffMode()) {
                        proxyCount++;
                        if (targetServer.isEmpty() || targetServer.equalsIgnoreCase(state.getLastServer())) {
                            targetCount++;
                        }
                    }
                }

                try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
                     DataOutputStream out = new DataOutputStream(byteOut)) {
                    out.writeUTF(StaffStateManager.getStaffCountResponse());
                    out.writeUTF(targetServer);
                    out.writeInt(targetCount);
                    out.writeInt(proxyCount);
                    
                    byte[] responseData = byteOut.toByteArray();
                    
                    // Send back to originServer
                    server.getServer(originServer).ifPresent(s -> s.sendPluginMessage(CHANNEL, responseData));
                }
            } catch (IOException ignored) {}
            
            event.setResult(PluginMessageEvent.ForwardResult.handled());
            return;
        }

        if (stateManager.isDebug()) {
            logger.info(PREFIX + "[debug] Received " + subChannel + " from " + originServerName + ".");
        }

        // Forward to all other servers
        for (RegisteredServer registeredServer : server.getAllServers()) {
            String targetName = registeredServer.getServerInfo().getName();
            if (targetName.equals(originServerName)) continue;
            if (registeredServer.getPlayersConnected().isEmpty()) continue;

            registeredServer.sendPluginMessage(CHANNEL, event.getData());
        }

        event.setResult(PluginMessageEvent.ForwardResult.handled());
    }

    @Subscribe
    public void onServerSwitch(ServerPostConnectEvent event) {
        if (!stateManager.isSyncEnabled()) return;

        Player player = event.getPlayer();
        if (player.getCurrentServer().isEmpty()) return;

        String targetServer = player.getCurrentServer().get().getServerInfo().getName();
        byte[] stateData = stateManager.buildStateResponse(player.getUniqueId(), targetServer);

        if (stateData != null) {
            // Send state to the new server on next tick
            server.getScheduler().buildTask(this, () -> {
                player.getCurrentServer().ifPresent(conn -> {
                    conn.getServer().sendPluginMessage(CHANNEL, stateData);
                    if (stateManager.isDebug()) {
                        logger.info(PREFIX + "[debug] State forwarded to " + targetServer + " for " + player.getUsername() + ".");
                    }
                });
            }).schedule();
        }
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        // Keep state for a while in case they reconnect, but clean frozen state
        com.craftersstaff.proxy.shared.StaffState state = stateManager.getState(event.getPlayer().getUniqueId());
        if (state != null) {
            state.setFrozen(false);
        }
    }

    // ---- Config loading (simple YAML-like key=value parser) ----

    private void loadConfig() {
        try {
            Files.createDirectories(dataDirectory);
            Path configFile = dataDirectory.resolve("config.yml");

            if (!Files.exists(configFile)) {
                // Copy default config from resources
                try (InputStream in = getClass().getClassLoader().getResourceAsStream("proxy-config.yml")) {
                    if (in != null) {
                        Files.copy(in, configFile);
                        logger.info(PREFIX + "config.yml created with the defaults.");
                    }
                }
            }

            config = parseSimpleYaml(configFile);

            boolean syncEnabled = getConfigBool("sync.enabled", true);
            boolean syncStaff = getConfigBool("sync.staff-mode", true);
            boolean syncVanish = getConfigBool("sync.vanish", true);
            boolean syncFreeze = getConfigBool("sync.freeze", true);
            boolean debug = getConfigBool("debug", false);

            stateManager.configure(syncEnabled, syncStaff, syncVanish, syncFreeze, debug);

        } catch (IOException e) {
            // Parsing never runs, so the getters have to read from an empty map instead of a null one.
            config = new HashMap<>();
            logger.error(PREFIX + "[x] Could not read config.yml, running on defaults: " + e.getMessage());
        }
    }

    private Map<String, Object> parseSimpleYaml(Path file) throws IOException {
        Map<String, Object> map = new HashMap<>();
        String[] prefixStack = new String[10];
        int[] indentStack = new int[10];
        int depth = 0;

        for (String line : Files.readAllLines(file)) {
            if (line.trim().isEmpty() || line.trim().startsWith("#")) continue;

            int indent = 0;
            while (indent < line.length() && line.charAt(indent) == ' ') indent++;

            String trimmed = line.trim();
            if (!trimmed.contains(":")) continue;

            int colonIdx = trimmed.indexOf(':');
            String key = trimmed.substring(0, colonIdx).trim();
            String value = trimmed.substring(colonIdx + 1).trim();

            // Adjust depth
            while (depth > 0 && indent <= indentStack[depth - 1]) {
                depth--;
            }

            // Build full key path
            StringBuilder fullKey = new StringBuilder();
            for (int i = 0; i < depth; i++) {
                fullKey.append(prefixStack[i]).append(".");
            }
            fullKey.append(key);

            if (value.isEmpty()) {
                // This is a section
                if (depth < prefixStack.length) {
                    prefixStack[depth] = key;
                    indentStack[depth] = indent;
                    depth++;
                }
            } else {
                // Remove quotes
                if ((value.startsWith("\"") && value.endsWith("\"")) ||
                    (value.startsWith("'") && value.endsWith("'"))) {
                    value = value.substring(1, value.length() - 1);
                }
                map.put(fullKey.toString(), value);
            }
        }
        return map;
    }

    private String getConfigString(String key, String def) {
        if (config == null) return def;
        Object val = config.get(key);
        return val != null ? val.toString() : def;
    }

    private boolean getConfigBool(String key, boolean def) {
        if (config == null) return def;
        Object val = config.get(key);
        if (val == null) return def;
        return Boolean.parseBoolean(val.toString());
    }
}
