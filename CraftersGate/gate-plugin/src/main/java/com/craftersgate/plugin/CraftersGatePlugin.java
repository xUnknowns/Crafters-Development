package com.craftersgate.plugin;

import com.craftersgate.api.CraftersGateApi;
import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.GateTransport;
import com.craftersgate.api.GateVersions;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.actuator.GateActuator;
import com.craftersgate.plugin.actuator.GateEffectRegistry;
import com.craftersgate.plugin.actuator.GateMessages;
import com.craftersgate.plugin.actuator.GateThreads;
import com.craftersgate.plugin.actuator.effects.NoticeEffectHandler;
import com.craftersgate.plugin.auth.AuthSessionGuard;
import com.craftersgate.plugin.bus.BackendBus;
import com.craftersgate.plugin.bus.BackendObservers;
import com.craftersgate.plugin.bus.StaffCommandBridge;
import com.craftersgate.plugin.natives.GateTelemetryConfig;
import com.craftersgate.plugin.natives.GateTelemetryReporter;
import com.craftersgate.plugin.natives.NativeGate;
import com.craftersgate.plugin.natives.NativeLoader;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;

/**
 * CraftersGate: the translation layer between Minecraft and the native Rust core.
 *
 * <p>Lifecycle contract:</p>
 * <ol>
 *   <li>{@link #onLoad()} extracts the platform binary into
 *       {@code plugins/CraftersGate/natives/<platform>/}, maps it and verifies the protocol
 *       handshake. Loading here (not in {@code onEnable}) means satellites declared with
 *       {@code depend: [CraftersGate]} find a ready core when their own {@code onEnable} runs.</li>
 *   <li>{@link #onEnable()} publishes {@link CraftersGateApi} through the services manager.</li>
 * </ol>
 *
 * <p>A failure at any point downgrades to "no core" instead of disabling the server: the
 * satellites are expected to keep running on their own Java path.</p>
 */
public final class CraftersGatePlugin extends JavaPlugin {

    /** Must match {@code project.version}; the banner prints this, not the descriptor. */
    public static final String VERSION = "2.6";

    private GatePlatform platform = GatePlatform.UNSUPPORTED;
    private BackendPlatform backendPlatform;
    private boolean nativeReady;
    private GateActuator actuator;
    private AuthSessionGuard authGuard;
    /** Staged binary, kept only so the startup block can name the file it mapped. */
    private Path library;
    /** Start of {@link #onLoad()}, so the Ready row measures the whole boot. */
    private final long bootStartedNanos = System.nanoTime();

    @Override
    public void onLoad() {
        backendPlatform = BackendPlatform.detect();
        if (!backendPlatform.isSupported()) {
            GateConsole.error(getLogger(), backendPlatform.rejectionReason());
            return;
        }

        platform = GatePlatform.current();

        if (!platform.isSupported()) {
            GateConsole.error(getLogger(), "No native binary is packaged for "
                    + System.getProperty("os.name") + " / " + System.getProperty("os.arch")
                    + " (the arch must be x86_64). CraftersGate stays offline.");
            return;
        }

        try {
            library = NativeLoader.extract(
                    getDataFolder().toPath(), platform, getClass().getClassLoader(), getLogger());

            if (!NativeGate.loadQuietly(library, getLogger())) {
                return;
            }

            String greeting = NativeGate.ping();
            int protocol = NativeGate.protocolVersion();

            if (protocol != GateVersions.PROTOCOL_VERSION) {
                GateConsole.error(getLogger(), "Protocol mismatch: the binary speaks v" + protocol
                        + " but this plugin expects v" + GateVersions.PROTOCOL_VERSION
                        + ". The JAR and the native library have to ship together.");
                return;
            }

            nativeReady = true;
            printHandshake(greeting, protocol);
        } catch (IOException failure) {
            GateConsole.error(getLogger(), "Could not prepare the native core.", failure);
        }
    }

    @Override
    public void onEnable() {
        if (backendPlatform == null) {
            backendPlatform = BackendPlatform.detect();
        }
        if (!backendPlatform.isSupported()) {
            StartupLog log = startupLog();
            log.rule();
            log.brand("CRAFTERSGATE", VERSION);
            log.tagline("Native Rust core and proxy bus for the Crafters suite");
            log.rule();
            log.field("Platform", "&c" + backendPlatform.summary() + " (UNSUPPORTED)");
            log.field("Status", "&cDISABLED &7- unsupported server software or version");
            log.note("&c" + backendPlatform.rejectionReason());
            log.rule();
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        saveDefaultConfig();
        reloadConfig();
        registerCommands();

        if (!nativeReady) {
            StartupLog log = startupLog();
            log.rule();
            log.brand("CRAFTERSGATE", VERSION);
            log.tagline("Native Rust core and proxy bus for the Crafters suite");
            log.rule();
            log.field("Platform", "&b" + backendPlatform.summary() + "&7 | " + platform.id());
            log.field("Status", "&cOFFLINE &7- no usable native core");
            log.note("Satellites must fall back to their Java path.");
            log.rule();
            return;
        }

        GateMessages messages = GateMessages.load(getClass().getClassLoader(), getLogger());
        GateTelemetryReporter.reloadAndConfigure(
                getDataFolder().toPath(), getClass().getClassLoader(), VERSION);
        reloadConfig();
        NativeGate.updateTelemetrySample(Bukkit.getOnlinePlayers().size());
        GateTelemetryReporter.LogSink telemetrySink = telemetrySink();
        Bukkit.getScheduler().runTaskTimer(
                this,
                () -> {
                    NativeGate.updateTelemetrySample(Bukkit.getOnlinePlayers().size());
                    GateTelemetryReporter.drainPendingNotices(telemetrySink);
                },
                100L,
                200L);

        GateActuator built = new GateActuator(
                new GateEffectRegistry(),
                Bukkit::getPlayer,
                GateThreads.bukkit(this),
                getLogger());
        // The only effect CraftersGate can apply on its own. Satellites add theirs through
        // CraftersGateApi#registerEffect once they have their own message files.
        built.registerEffect(new NoticeEffectHandler(messages));
        authGuard = AuthSessionGuard.install(this);
        built.registerEffect(authGuard);
        actuator = built;

        GateRuntime runtime = new GateRuntime(platform, actuator);
        getServer().getServicesManager().register(
                CraftersGateApi.class, runtime, this, ServicePriority.Normal);
        // Second registration of the same instance. Satellites that embed their own copy of
        // gate-api cannot share the CraftersGateApi type across plugin class loaders, but they can
        // share an interface whose only payload is byte[] - see GateTransport.
        getServer().getServicesManager().register(
                GateTransport.class, runtime, this, ServicePriority.Normal);
        int handlers = actuator.registry().size();
        String mode = installBus();

        StartupLog log = startupLog();
        log.rule();
        log.field("Backend", "&b" + backendPlatform.summary());
        log.field("API", "&aCraftersGateApi&7 + &aGateTransport &7published");
        log.field("Effects", "&f" + handlers + "&7 handler" + (handlers == 1 ? "" : "s")
                + " registered");
        log.field("Mode", mode);
        log.ready(elapsed());
    }

    /**
     * Opens the proxy link when this server is a backend of a network install.
     *
     * <p>Standalone installs do not need it: CraftersStaff runs on the same server, registers its
     * own richer handlers through the API and never speaks the bus. Deciding on the presence of the
     * satellite keeps the plugin zero-config - no file says which mode this server is in.</p>
     */
    private String installBus() {
        if (getServer().getPluginManager().getPlugin("CraftersStaff") != null) {
            return "&aStandalone &7- CraftersStaff is local, proxy bus off";
        }
        BackendBus bus = BackendBus.install(this, actuator, authGuard);
        BackendObservers.install(this, bus);
        // The satellite lives on the proxy, so the commands it completes are replayed here.
        StaffCommandBridge.install(this);
        scheduleProxyFallbackCheck(bus);
        return "&bNetwork backend &7- effects and menus arrive on the proxy bus";
    }

    private void scheduleProxyFallbackCheck(BackendBus bus) {
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (bus.hasHeardProxy()) return;
            Bukkit.getScheduler().runTaskLater(this, () -> {
                if (!bus.hasHeardProxy()) {
                    GateConsole.info(getLogger(),
                            "No proxy bus handshake after 2 attempts; operating in STANDALONE mode.");
                }
            }, 20L);
        }, 20L);
    }

    @Override
    public void onDisable() {
        Bukkit.getScheduler().cancelTasks(this);
        GateTelemetryReporter.notifyShutdown();
        if (actuator != null) {
            StartupLog log = startupLog();
            log.rule();
            log.field("Effects", "&f" + actuator.appliedCount() + "&7 applied &8| &f"
                    + actuator.skippedCount() + "&7 skipped &8| &f"
                    + actuator.failedCount() + "&7 failed");
            log.note("&8Disabled - the proxy bus is released.");
            log.rule();
        } else {
            GateConsole.info(getLogger(), "Disabled.");
        }
    }

    private void registerCommands() {
        PluginCommand crafters = getCommand("crafters");
        if (crafters != null) {
            GateBukkitCommand handler = new GateBukkitCommand(this);
            crafters.setExecutor(handler);
            crafters.setTabCompleter(handler);
            GateTelemetryConfig.MessageTemplates messages = GateTelemetryReporter.loadCommandMessages(
                    getDataFolder().toPath(), getClass().getClassLoader());
            crafters.setPermissionMessage(GateTelemetryReporter.formatSingleMessage(
                    messages.noPermission(), messages));
        }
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

    /** Boot time in whole milliseconds: the number an admin compares between restarts. */
    private String elapsed() {
        return (System.nanoTime() - bootStartedNanos) / 1_000_000L + " ms";
    }

    /** The console-sender sink, the only one on Bukkit that turns {@code &} codes into colour. */
    private StartupLog startupLog() {
        return StartupLog.colored(line -> Bukkit.getConsoleSender().sendMessage(line));
    }

    /** {@code true} when the library is mapped and the protocol handshake passed. */
    public boolean isNativeReady() {
        return nativeReady;
    }

    /**
     * Prints the identity block. The Core row is the string produced by Rust, which is what proves
     * the round-trip reached the core and came back.
     */
    private void printHandshake(String greeting, int protocol) {
        StartupLog log = startupLog();
        log.rule();
        log.brand("CRAFTERSGATE", VERSION);
        log.tagline("Native Rust core and proxy bus for the Crafters suite");
        log.rule();
        log.field("Backend", "&a" + (backendPlatform != null ? backendPlatform.summary() : "Paper/Purpur"));
        log.field("Platform", "&b" + platform.id() + "&7 | Java "
                + System.getProperty("java.version"));
        log.field("Core", "&a" + greeting);
        log.field("Protocol", "&f" + protocol + "&7 | bus &f" + GateWire.VERSION);
        if (library != null) {
            log.field("Library", "&8" + library);
        }
        log.rule();
    }
}
