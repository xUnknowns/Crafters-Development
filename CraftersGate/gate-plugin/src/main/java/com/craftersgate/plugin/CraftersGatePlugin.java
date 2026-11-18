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
import com.craftersgate.plugin.bus.BackendBus;
import com.craftersgate.plugin.bus.BackendObservers;
import com.craftersgate.plugin.bus.StaffCommandBridge;
import com.craftersgate.plugin.natives.NativeGate;
import com.craftersgate.plugin.natives.NativeLoader;
import org.bukkit.Bukkit;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Level;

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

    private static final String PREFIX = "[CraftersGate] ";
    private static final String RULE = "--------------------------------------------------";

    /** Must match {@code project.version}; the banner prints this, not the descriptor. */
    public static final String VERSION = "1.2";

    private GatePlatform platform = GatePlatform.UNSUPPORTED;
    private boolean nativeReady;
    private GateActuator actuator;

    @Override
    public void onLoad() {
        platform = GatePlatform.current();

        if (!platform.isSupported()) {
            getLogger().severe(PREFIX + "No native binary is packaged for "
                    + System.getProperty("os.name") + " / " + System.getProperty("os.arch")
                    + " (arch must be x86_64). CraftersGate will stay offline.");
            return;
        }

        try {
            Path library = NativeLoader.extract(
                    getDataFolder().toPath(), platform, getClass().getClassLoader(), getLogger());
            getLogger().info(PREFIX + "Native library staged at " + library);

            if (!NativeGate.loadQuietly(library, getLogger())) {
                return;
            }

            String greeting = NativeGate.ping();
            int protocol = NativeGate.protocolVersion();

            if (protocol != GateVersions.PROTOCOL_VERSION) {
                getLogger().severe(PREFIX + "Protocol mismatch: binary speaks v" + protocol
                        + " but the plugin expects v" + GateVersions.PROTOCOL_VERSION
                        + ". The JAR and the native library must ship together.");
                return;
            }

            nativeReady = true;
            printHandshake(greeting, protocol);
        } catch (IOException failure) {
            getLogger().log(Level.SEVERE, PREFIX + "Could not prepare the native core", failure);
        }
    }

    @Override
    public void onEnable() {
        if (!nativeReady) {
            getLogger().warning(PREFIX + "Starting without a native core. Satellites must use their Java path.");
            return;
        }

        GateMessages messages = GateMessages.load(getClass().getClassLoader(), getLogger());

        GateActuator built = new GateActuator(
                new GateEffectRegistry(),
                Bukkit::getPlayer,
                GateThreads.bukkit(this),
                getLogger());
        // The only effect CraftersGate can apply on its own. Satellites add theirs through
        // CraftersGateApi#registerEffect once they have their own message files.
        built.registerEffect(new NoticeEffectHandler(messages));
        actuator = built;

        GateRuntime runtime = new GateRuntime(platform, actuator);
        getServer().getServicesManager().register(
                CraftersGateApi.class, runtime, this, ServicePriority.Normal);
        // Second registration of the same instance. Satellites that embed their own copy of
        // gate-api cannot share the CraftersGateApi type across plugin class loaders, but they can
        // share an interface whose only payload is byte[] - see GateTransport.
        getServer().getServicesManager().register(
                GateTransport.class, runtime, this, ServicePriority.Normal);
        getLogger().info(PREFIX + "API published as CraftersGateApi ("
                + actuator.registry().size() + " effect handler registered).");

        installBus();
    }

    /**
     * Opens the proxy link when this server is a backend of a network install.
     *
     * <p>Standalone installs do not need it: CraftersStaff runs on the same server, registers its
     * own richer handlers through the API and never speaks the bus. Deciding on the presence of the
     * satellite keeps the plugin zero-config - no file says which mode this server is in.</p>
     */
    private void installBus() {
        if (getServer().getPluginManager().getPlugin("CraftersStaff") != null) {
            getLogger().info(PREFIX + "CraftersStaff is local: standalone mode, proxy bus off.");
            return;
        }
        BackendBus bus = BackendBus.install(this, actuator);
        BackendObservers.install(this, bus);
        // The satellite lives on the proxy, so the commands it completes are replayed here.
        StaffCommandBridge.install(this);
        getLogger().info(PREFIX + "No local satellite: this server is a network backend. "
                + "Effects and menus arrive on the proxy bus; mining and TPS go back up.");
    }

    @Override
    public void onDisable() {
        if (actuator != null) {
            getLogger().info(PREFIX + "Effects: " + actuator.appliedCount() + " applied, "
                    + actuator.skippedCount() + " skipped, " + actuator.failedCount() + " failed.");
        }
        getLogger().info(PREFIX + "Disabled.");
    }

    /** {@code true} when the library is mapped and the protocol handshake passed. */
    public boolean isNativeReady() {
        return nativeReady;
    }

    /**
     * Prints the startup block. The middle line is the string produced by Rust, which is what
     * proves the round-trip reached the core and came back.
     */
    private void printHandshake(String greeting, int protocol) {
        getLogger().info(RULE);
        getLogger().info(" CraftersGate v" + VERSION + " | " + platform.id()
                + " | protocol " + protocol + " | bus v" + GateWire.VERSION);
        getLogger().info(" " + greeting);
        getLogger().info(RULE);
    }
}
