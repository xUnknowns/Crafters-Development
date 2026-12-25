package com.craftersgate.proxy.bungee;

import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.GateVersions;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.GateConsole;
import com.craftersgate.plugin.StartupLog;
import com.craftersgate.plugin.bus.GateBusFrame;
import com.craftersgate.plugin.natives.GateTelemetryReporter;
import com.craftersgate.plugin.natives.NativeGate;
import com.craftersgate.plugin.natives.NativeLoader;
import com.craftersgate.proxy.ProxyGate;
import net.md_5.bungee.api.event.PlayerDisconnectEvent;
import net.md_5.bungee.api.event.ServerConnectedEvent;
import net.md_5.bungee.api.plugin.Listener;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.scheduler.ScheduledTask;
import net.md_5.bungee.event.EventHandler;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * CraftersGate on BungeeCord (and Waterfall, which shares the API).
 *
 * <p>Same division of labour as the Velocity build: the core runs here, the world stays on the
 * backends, and the two talk over plugin messaging. Nothing is written to the data folder, so a
 * proxy install is a single dropped JAR.</p>
 *
 * <p>Compiled against BungeeCord 1.21: {@code sendData}, {@code registerChannel} and the plugin
 * message event have been stable for far longer than that, so the same class runs on older
 * proxies too.</p>
 */
public final class CraftersGateBungee extends Plugin implements Listener {

    /** Must match {@code project.version}; a plugin.yml cannot carry Maven properties here. */
    public static final String VERSION = "2.6";

    private ProxyGate gate;
    private BungeeTransport transport;
    private ScheduledTask telemetryTask;

    @Override
    public void onEnable() {
        GatePlatform platform = GatePlatform.current();
        if (!platform.isSupported()) {
            GateConsole.error(getLogger(), "No native binary is packaged for "
                    + System.getProperty("os.name") + " / " + System.getProperty("os.arch")
                    + " (the arch must be x86_64). CraftersGate stays offline.");
            return;
        }

        try {
            Path library = NativeLoader.extract(getDataFolder().toPath(), platform,
                    getClass().getClassLoader(), getLogger()::fine, getLogger()::warning);

            if (!NativeGate.loadQuietly(library, getLogger())) {
                return;
            }

            int protocol = NativeGate.protocolVersion();
            if (protocol != GateVersions.PROTOCOL_VERSION) {
                GateConsole.error(getLogger(), "Protocol mismatch: the binary speaks v" + protocol
                        + " but this plugin expects v" + GateVersions.PROTOCOL_VERSION
                        + ". The JAR and the native library have to ship together.");
                return;
            }

            transport = new BungeeTransport(this);
            gate = new ProxyGate(log(), transport);
            transport.bind(gate);

            GateTelemetryReporter.reloadAndConfigure(
                    getDataFolder().toPath(), getClass().getClassLoader(), VERSION);
            NativeGate.updateTelemetrySample(getProxy().getOnlineCount());
            GateTelemetryReporter.LogSink telemetrySink = telemetrySink();
            telemetryTask = getProxy().getScheduler().schedule(
                    this,
                    () -> {
                        NativeGate.updateTelemetrySample(getProxy().getOnlineCount());
                        GateTelemetryReporter.drainPendingNotices(telemetrySink);
                    },
                    10,
                    10,
                    TimeUnit.SECONDS);

            getProxy().getPluginManager().registerCommand(this, new GateBungeeCommand(this));
            getProxy().getPluginManager().registerListener(this, this);
            getProxy().getPluginManager().registerListener(this, transport);
            getProxy().registerChannel(GateBusFrame.CHANNEL);
            gate.announce(VERSION);

            StartupLog log = StartupLog.plain(getLogger()::info);
            log.rule();
            log.brand("CRAFTERSGATE", VERSION);
            log.tagline("Native Rust core and proxy bus for the Crafters suite");
            log.rule();
            log.field("Platform", platform.id() + " (" + transport.platform()
                    + ") | Java " + System.getProperty("java.version"));
            log.field("Core", NativeGate.ping());
            log.field("Protocol", protocol + " | bus " + GateWire.VERSION);
            log.field("Library", library.toString());
            log.field("Mode", "Proxy host - CraftersStaff/CraftersBan run here, one Gate per backend");
            log.rule();
        } catch (IOException failure) {
            GateConsole.error(getLogger(), "Could not prepare the native core: " + failure.getMessage());
        }
    }

    @EventHandler
    public void onServerConnected(ServerConnectedEvent event) {
        if (gate == null || event.getPlayer() == null) return;
        java.util.UUID uuid = event.getPlayer().getUniqueId();
        getProxy().getScheduler().schedule(this, () ->
                gate.dispatch(GateEnvelope.of(GateWire.LoginEvent.QUERY_AUTH_STATE, uuid)),
                200, TimeUnit.MILLISECONDS);
    }

    @EventHandler
    public void onPlayerDisconnect(PlayerDisconnectEvent event) {
        if (gate != null && event.getPlayer() != null) {
            gate.dispatch(GateEnvelope.of(GateWire.LoginEvent.AUTH_PLAYER_QUIT, event.getPlayer().getUniqueId()));
        }
    }

    @Override
    public void onDisable() {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        GateTelemetryReporter.notifyShutdown();
        if (transport != null) {
            getProxy().unregisterChannel(GateBusFrame.CHANNEL);
        }
        GateConsole.info(getLogger(), "Disabled - the proxy bus is released.");
    }

    /** The proxy gate, for a satellite that wants to dispatch envelopes. */
    public ProxyGate gate() {
        return gate;
    }

    /** Class-loader neutral proxy dispatch entry point used by proxy satellites. */
    public byte[] dispatchBusBytes(byte[] request) {
        if (gate == null) {
            return com.craftersgate.api.wire.GateDecision.cancel(0L, "gate.error.proxy_offline").encode();
        }
        return gate.dispatchBytes(request);
    }

    private GateTelemetryReporter.LogSink telemetrySink() {
        return new GateTelemetryReporter.LogSink() {
            @Override
            public void info(String message) {
                getLogger().info(message);
            }

            @Override
            public void warn(String message) {
                getLogger().warning("[!] " + message);
            }

            @Override
            public void debug(String message) {
                getLogger().fine("[debug] " + message);
            }
        };
    }

    private ProxyGate.Log log() {
        return new ProxyGate.Log() {
            @Override
            public void info(String message) {
                getLogger().info(message);
            }

            @Override
            public void warn(String message, Throwable error) {
                if (error == null) {
                    getLogger().warning(message);
                } else {
                    getLogger().log(java.util.logging.Level.WARNING, message, error);
                }
            }
        };
    }
}
