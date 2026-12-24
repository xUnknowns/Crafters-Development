package com.craftersstaff.proxy.bungee;

import com.craftersstaff.proxy.shared.ProxyCommandBridge;
import com.craftersstaff.proxy.shared.StaffStateManager;
import net.md_5.bungee.api.ProxyServer;
import net.md_5.bungee.api.config.ServerInfo;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.connection.Server;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.PluginMessageEvent;
import net.md_5.bungee.api.event.ServerSwitchEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.scheduler.ScheduledTask;
import net.md_5.bungee.config.Configuration;
import net.md_5.bungee.config.ConfigurationProvider;
import net.md_5.bungee.config.YamlConfiguration;
import net.md_5.bungee.event.EventHandler;

import java.io.*;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;

/**
 * CraftersStaff BungeeCord Proxy Bridge
 * This class is only loaded when running on BungeeCord/Waterfall
 */
public class CraftersStaffBungee extends Plugin implements Listener {

    /** Same prefix on every proxy line, so the bridge is easy to grep in a shared log. */
    private static final String PREFIX = "[CraftersStaff] ";
    private static final String CHANNEL = "craftersstaff:main";
    private static final int MAX_MESSAGE_BYTES = 30_000;
    private final StaffStateManager stateManager = new StaffStateManager();
    private Configuration config;
    private ScheduledTask telemetryTask;
    private boolean gateVerified;

    @Override
    public void onEnable() {
        loadConfig();
        if (!verifyGateBridge()) {
            getLogger().severe(PREFIX + "[x] Disabling CraftersStaff proxy bridge due to missing or incompatible CraftersGate.");
            return;
        }

        getProxy().registerChannel(CHANNEL);
        getProxy().getPluginManager().registerListener(this, this);

        // Same catalogue as Velocity: the proxy resolves the players, the backend runs the command.
        BungeeCommands.register(this, new ProxyCommandBridge(new BungeeNetwork(getProxy(), getLogger(), CHANNEL)));

        reportGateTelemetry(true);
        telemetryTask = getProxy().getScheduler().schedule(
                this, () -> reportGateTelemetry(true), 5, 5, TimeUnit.MINUTES);

        String proxyBrand = detectProxyBrand();
        getLogger().info(PREFIX + "Proxy bridge online on " + proxyBrand + " (CraftersGate handshake verified, protocol v"
                + com.craftersgate.api.GateVersions.PROTOCOL_VERSION + ").");
        getLogger().info(PREFIX + "Storage   " + config.getString("storage.type", "LOCAL")
                + " | State sync   " + (stateManager.isSyncEnabled() ? "on" : "off"));
    }

    @Override
    public void onDisable() {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        if (gateVerified) {
            reportGateTelemetry(false);
        }
        getProxy().unregisterChannel(CHANNEL);
        getProxy().getPluginManager().unregisterListeners(this);
        getLogger().info(PREFIX + "Proxy bridge offline, the staff channel was released.");
    }

    private String detectProxyBrand() {
        String name = getProxy().getName();
        if (name != null && name.toLowerCase(java.util.Locale.ROOT).contains("waterfall")) {
            return "Waterfall";
        }
        try {
            Class.forName("io.github.waterfallmc.waterfall.conf.WaterfallConfiguration",
                    false, getClass().getClassLoader());
            return "Waterfall";
        } catch (Throwable ignored) {
            return "BungeeCord";
        }
    }

    private boolean verifyGateBridge() {
        Plugin gate = getProxy().getPluginManager().getPlugin("CraftersGate");
        if (gate == null) {
            getLogger().severe(PREFIX + "[x] CraftersGate is required on BungeeCord/Waterfall to run CraftersStaff.");
            return false;
        }
        try {
            Class<?> nativeGate = Class.forName(
                    "com.craftersgate.plugin.natives.NativeGate", true, gate.getClass().getClassLoader());
            boolean loaded = (Boolean) nativeGate.getMethod("isLoaded").invoke(null);
            if (!loaded) {
                getLogger().severe(PREFIX + "[x] CraftersGate native core is offline. Check CraftersGate startup logs.");
                return false;
            }
            int remoteProtocol = (Integer) nativeGate.getMethod("protocolVersion").invoke(null);
            if (remoteProtocol != com.craftersgate.api.GateVersions.PROTOCOL_VERSION) {
                getLogger().severe(PREFIX + "[x] Protocol mismatch with CraftersGate: expected v"
                        + com.craftersgate.api.GateVersions.PROTOCOL_VERSION + ", found v" + remoteProtocol + ".");
                return false;
            }
            gateVerified = true;
            return true;
        } catch (Throwable failure) {
            getLogger().severe(PREFIX + "[x] Could not verify CraftersGate API/protocol: " + failure.getMessage());
            return false;
        }
    }

    private void reportGateTelemetry(boolean active) {
        try {
            Plugin gate = getProxy().getPluginManager().getPlugin("CraftersGate");
            if (gate == null) {
                return;
            }
            boolean enabled = active && (config == null || config.getBoolean("telemetry.enabled", true));
            String version = getDescription() != null && getDescription().getVersion() != null
                    ? getDescription().getVersion()
                    : "3.9";
            Class<?> nativeGate = Class.forName(
                    "com.craftersgate.plugin.natives.NativeGate", true, gate.getClass().getClassLoader());
            boolean loaded = (Boolean) nativeGate.getMethod("isLoaded").invoke(null);
            if (!loaded) {
                return;
            }
            nativeGate.getMethod("reportPluginTelemetry", String.class, boolean.class, boolean.class, String.class)
                    .invoke(null, "CraftersStaff", true, enabled, version);
        } catch (Throwable ignored) {
        }
    }

    @EventHandler
    public void onPluginMessage(PluginMessageEvent event) {
        if (!event.getTag().equals(CHANNEL)) return;
        if (!(event.getSender() instanceof Server)) return;
        if (event.getData() == null || event.getData().length == 0) return;
        if (event.getData().length > MAX_MESSAGE_BYTES) {
            getLogger().warning(PREFIX + "Rejected oversized frame on " + CHANNEL + " (" + event.getData().length + " bytes).");
            event.setCancelled(true);
            return;
        }

        Server origin = (Server) event.getSender();
        String originName = origin.getInfo().getName();

        // Parse and store state if it's a STAFF_MODE_UPDATE
        String subChannel = stateManager.handleIncomingMessage(event.getData());

        if (subChannel.equals(StaffStateManager.getStaffCountRequest())) {
            try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(event.getData()))) {
                in.readUTF(); // Skip subChannel
                String originServerParsed = in.readUTF();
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
                    ServerInfo serverInfo = ProxyServer.getInstance().getServerInfo(originServerParsed);
                    if (serverInfo != null && !serverInfo.getPlayers().isEmpty()) {
                        serverInfo.sendData(CHANNEL, responseData);
                    }
                }
            } catch (IOException ignored) {}
            
            event.setCancelled(false);
            return;
        }

        if (stateManager.isDebug()) {
            getLogger().info(PREFIX + "[debug] Received " + subChannel + " from " + originName + ".");
        }

        // Forward to all other servers
        for (ServerInfo server : ProxyServer.getInstance().getServersCopy().values()) {
            if (server.getName().equals(originName)) continue;
            if (server.getPlayers().isEmpty()) continue;

            ProxiedPlayer carrier = server.getPlayers().iterator().next();
            if (carrier != null && carrier.getServer() != null) {
                carrier.getServer().sendData(CHANNEL, event.getData());
            }
        }

        event.setCancelled(false);
    }

    @EventHandler
    public void onServerSwitch(ServerSwitchEvent event) {
        if (!stateManager.isSyncEnabled()) return;

        ProxiedPlayer player = event.getPlayer();
        if (player.getServer() == null) return;

        String targetServer = player.getServer().getInfo().getName();
        byte[] stateData = stateManager.buildStateResponse(player.getUniqueId(), targetServer);

        if (stateData != null) {
            // Send state to new server after a small delay so the backend is ready
            getProxy().getScheduler().schedule(this, () -> {
                if (player.isConnected() && player.getServer() != null) {
                    player.getServer().sendData(CHANNEL, stateData);
                    if (stateManager.isDebug()) {
                        getLogger().info(PREFIX + "[debug] State forwarded to " + targetServer + " for " + player.getName() + ".");
                    }
                }
            }, 500, TimeUnit.MILLISECONDS);
        }
    }

    @EventHandler
    public void onDisconnect(PlayerDisconnectEvent event) {
        com.craftersstaff.proxy.shared.StaffState state = stateManager.getState(event.getPlayer().getUniqueId());
        if (state != null) {
            state.setFrozen(false);
        }
    }

    // ---- Config loading ----

    private void loadConfig() {
        try {
            if (!getDataFolder().exists()) {
                getDataFolder().mkdirs();
            }

            File configFile = new File(getDataFolder(), "config.yml");

            if (!configFile.exists()) {
                try (InputStream in = getResourceAsStream("proxy-config.yml")) {
                    if (in != null) {
                        Files.copy(in, configFile.toPath());
                        getLogger().info(PREFIX + "config.yml created with the defaults.");
                    }
                }
            }

            config = ConfigurationProvider.getProvider(YamlConfiguration.class).load(configFile);

            boolean syncEnabled = config.getBoolean("sync.enabled", true);
            boolean syncStaff = config.getBoolean("sync.staff-mode", true);
            boolean syncVanish = config.getBoolean("sync.vanish", true);
            boolean syncFreeze = config.getBoolean("sync.freeze", true);
            boolean debug = config.getBoolean("debug", false);

            stateManager.configure(syncEnabled, syncStaff, syncVanish, syncFreeze, debug);

        } catch (IOException e) {
            // Without a file the bridge still needs an object to read from, so it boots on defaults.
            config = new Configuration();
            getLogger().severe(PREFIX + "[x] Could not read config.yml, running on defaults: " + e.getMessage());
        }
    }
}
