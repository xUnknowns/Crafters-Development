package dev.xunknown.craftersfastauth;

/*
 * CraftersFastAuth — Main Plugin Class
 * Connects ProtocolLib packet listening with CraftersLogin authentication.
 */

import dev.xunknown.craftersfastauth.bridge.CraftersLoginBridge;
import dev.xunknown.craftersfastauth.listener.ConnectionListener;
import dev.xunknown.craftersfastauth.listener.PacketListener;
import dev.xunknown.craftersfastauth.session.PremiumSession;
import dev.xunknown.craftersfastauth.mojang.MojangResolver;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class CraftersFastAuth extends JavaPlugin {

    // Store active login sessions while the player goes through the encryption handshake
    private final Map<String, PremiumSession> activeSessions = new ConcurrentHashMap<>();

    private CraftersLoginBridge bridge;
    private MojangResolver mojangResolver;
    
    // Server is fully loaded and ready to accept connections
    private boolean serverReady = false;

    @Override
    public void onEnable() {
        // Initialize Mojang resolver for checking premium status and verifying session
        mojangResolver = new MojangResolver();

        // Initialize CraftersLogin bridge
        bridge = new CraftersLoginBridge(getLogger());
        if (!bridge.initialize()) {
            getLogger().severe("Could not initialize bridge with CraftersLogin! Premium auto-login disabled.");
            // We do not disable the plugin, just in case CraftersLogin loads later or reloads
        }

        // Register event listeners
        getServer().getPluginManager().registerEvents(new ConnectionListener(this), this);

        // Register ProtocolLib packet listener
        if (getServer().getPluginManager().isPluginEnabled("ProtocolLib")) {
            PacketListener.register(this);
            getLogger().info("ProtocolLib hooked successfully.");
        } else {
            getLogger().severe("ProtocolLib not found! CraftersFastAuth requires ProtocolLib to function.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }

        // Mark server as ready after all plugins have loaded (useful for PlayerLoginEvent)
        Bukkit.getScheduler().runTask(this, () -> {
            serverReady = true;
            getLogger().info("CraftersFastAuth enabled and ready.");
        });
    }

    @Override
    public void onDisable() {
        activeSessions.clear();
        serverReady = false;
        getLogger().info("CraftersFastAuth disabled.");
    }

    public CraftersLoginBridge getBridge() {
        return bridge;
    }

    public MojangResolver getMojangResolver() {
        return mojangResolver;
    }

    public boolean isServerReady() {
        return serverReady;
    }

    // ── Session Management ──────────────────────────────────────────────────

    public void putSession(InetSocketAddress address, PremiumSession session) {
        String key = address.getAddress().getHostAddress() + ":" + address.getPort();
        activeSessions.put(key, session);
    }

    public PremiumSession getSession(InetSocketAddress address) {
        String key = address.getAddress().getHostAddress() + ":" + address.getPort();
        return activeSessions.get(key);
    }

    public void removeSession(InetSocketAddress address) {
        String key = address.getAddress().getHostAddress() + ":" + address.getPort();
        activeSessions.remove(key);
    }
}
