package com.craftersgate.proxy.velocity;

import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.GateVersions;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.StartupLog;
import com.craftersgate.plugin.bus.GateBusFrame;
import com.craftersgate.plugin.natives.GateTelemetryReporter;
import com.craftersgate.plugin.natives.NativeGate;
import com.craftersgate.plugin.natives.NativeLoader;
import com.craftersgate.proxy.ProxyGate;
import com.google.inject.Inject;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.DisconnectEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.event.proxy.ProxyInitializeEvent;
import com.velocitypowered.api.event.proxy.ProxyShutdownEvent;
import com.velocitypowered.api.plugin.Plugin;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.scheduler.ScheduledTask;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;

/**
 * CraftersGate on Velocity.
 *
 * <p>The proxy runs the Rust core and nothing else: no YAML is created, no message file is copied,
 * and no world is touched. Effects that need a world are sent to the backend hosting the player on
 * the {@code craftersgate:bus} channel, which every backend CraftersGate answers on.</p>
 *
 * <p>This class is loaded only when the JAR is dropped into {@code plugins/} of a Velocity proxy;
 * a Paper server never looks at it, which is why one JAR can carry all three descriptors.</p>
 */
@Plugin(
        id = "craftersgate",
        name = "CraftersGate",
        version = CraftersGateVelocity.VERSION,
        description = "Native Rust core and proxy bus for the Crafters satellite plugins - Crafters Development intellectual property",
        authors = {"Crafters Development"},
        url = "https://craftersdevelopment.pages.dev/")
public final class CraftersGateVelocity {

    /** Must match {@code project.version}; the annotation cannot read Maven properties. */
    public static final String VERSION = "2.6";

    private static final String PREFIX = "[CraftersGate] ";

    private final ProxyServer server;
    private final Logger logger;
    private final Path dataDirectory;

    private ProxyGate gate;
    private VelocityTransport transport;
    private ScheduledTask telemetryTask;

    @Inject
    public CraftersGateVelocity(ProxyServer server, Logger logger, @DataDirectory Path dataDirectory) {
        this.server = server;
        this.logger = logger;
        this.dataDirectory = dataDirectory;
    }

    @Subscribe
    public void onProxyInitialize(ProxyInitializeEvent event) {
        GatePlatform platform = GatePlatform.current();
        if (!platform.isSupported()) {
            // Velocity hands out an slf4j logger, so the shared GateConsole sink does not apply here.
            logger.error(PREFIX + "[x] No native binary is packaged for "
                    + System.getProperty("os.name") + " / " + System.getProperty("os.arch")
                    + " (the arch must be x86_64). CraftersGate stays offline.");
            return;
        }

        try {
            Path library = NativeLoader.extract(
                    dataDirectory, platform, getClass().getClassLoader(),
                    logger::info, message -> logger.warn(message));

            if (!NativeGate.loadQuietly(library, logger::error)) {
                return;
            }

            int protocol = NativeGate.protocolVersion();
            if (protocol != GateVersions.PROTOCOL_VERSION) {
                logger.error(PREFIX + "[x] Protocol mismatch: the binary speaks v" + protocol
                        + " but this plugin expects v" + GateVersions.PROTOCOL_VERSION
                        + ". The JAR and the native library have to ship together.");
                return;
            }

            transport = new VelocityTransport(server, logger);
            gate = new ProxyGate(log(), transport);
            transport.bind(gate);

            GateTelemetryReporter.reloadAndConfigure(
                    dataDirectory, getClass().getClassLoader(), VERSION);
            NativeGate.updateTelemetrySample(server.getPlayerCount());
            GateTelemetryReporter.LogSink telemetrySink = telemetrySink();
            telemetryTask = server.getScheduler()
                    .buildTask(this, () -> {
                        NativeGate.updateTelemetrySample(server.getPlayerCount());
                        GateTelemetryReporter.drainPendingNotices(telemetrySink);
                    })
                    .delay(Duration.ofSeconds(10))
                    .repeat(Duration.ofSeconds(10))
                    .schedule();

            CommandMeta commandMeta = server.getCommandManager()
                    .metaBuilder("crafters")
                    .plugin(this)
                    .build();
            server.getCommandManager().register(
                    commandMeta, new GateVelocityCommand(this, server, dataDirectory));
            server.getEventManager().register(this, transport);
            server.getChannelRegistrar().register(VelocityTransport.CHANNEL);
            gate.announce(VERSION);

            StartupLog log = StartupLog.plain(logger::info);
            log.rule();
            log.brand("CRAFTERSGATE", VERSION);
            log.tagline("Native Rust core and proxy bus for the Crafters suite");
            log.rule();
            log.field("Platform", platform.id() + " (velocity) | Java " + System.getProperty("java.version"));
            log.field("Core", NativeGate.ping());
            log.field("Protocol", protocol + " | bus " + GateWire.VERSION);
            log.field("Library", library.toString());
            log.field("Mode", "Proxy host - CraftersStaff/CraftersBan run here, one Gate per backend");
            log.rule();
        } catch (IOException failure) {
            logger.error(PREFIX + "[x] Could not prepare the native core: " + failure.getMessage());
        }
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        if (gate == null || event.getPlayer() == null) return;
        java.util.UUID uuid = event.getPlayer().getUniqueId();
        server.getScheduler().buildTask(this, () ->
                gate.dispatch(GateEnvelope.of(GateWire.LoginEvent.QUERY_AUTH_STATE, uuid)))
                .delay(Duration.ofMillis(200))
                .schedule();
    }

    @Subscribe
    public void onDisconnect(DisconnectEvent event) {
        if (gate != null && event.getPlayer() != null) {
            gate.dispatch(GateEnvelope.of(GateWire.LoginEvent.AUTH_PLAYER_QUIT, event.getPlayer().getUniqueId()));
        }
    }

    @Subscribe
    public void onProxyShutdown(ProxyShutdownEvent event) {
        if (telemetryTask != null) {
            telemetryTask.cancel();
            telemetryTask = null;
        }
        GateTelemetryReporter.notifyShutdown();
        if (transport != null) {
            server.getChannelRegistrar().unregister(VelocityTransport.CHANNEL);
        }
        logger.info(PREFIX + "Disabled - the proxy bus is released.");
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
                logger.info(PREFIX + message);
            }

            @Override
            public void warn(String message) {
                logger.warn(PREFIX + "[!] " + message);
            }

            @Override
            public void debug(String message) {
                logger.debug(PREFIX + "[debug] " + message);
            }
        };
    }

    private ProxyGate.Log log() {
        return new ProxyGate.Log() {
            @Override
            public void info(String message) {
                logger.info(message);
            }

            @Override
            public void warn(String message, Throwable error) {
                if (error == null) {
                    logger.warn(message);
                } else {
                    logger.warn(message, error);
                }
            }
        };
    }

    /** Exposed for diagnostics: the bus channel as seen by Velocity. */
    public String channelId() {
        return GateBusFrame.CHANNEL;
    }
}
