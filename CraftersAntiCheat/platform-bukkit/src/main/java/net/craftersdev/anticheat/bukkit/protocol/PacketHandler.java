package net.craftersdev.anticheat.bukkit.protocol;

import net.craftersdev.anticheat.bukkit.event.EventBus;
import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import org.bukkit.plugin.Plugin;

/**
 * ProtocolLib integration registered at runtime ONLY if ProtocolLib is present on the server.
 * By avoiding direct static references to ProtocolLib classes from the plugin bootstrap,
 * the plugin boots correctly on servers that don't have ProtocolLib installed.
 */
public class PacketHandler {

    public static void registerSafe(Plugin plugin, CraftersAntiCheatCore core, EventBus eventBus) {
        try {
            Class.forName("com.comphenix.protocol.ProtocolLibrary");
        } catch (ClassNotFoundException e) {
            plugin.getLogger().info("ProtocolLib not detected: packet-level enhancements disabled.");
            return;
        }
        try {
            PacketHandlerBridge bridge = new PacketHandlerBridge(plugin, core.getDataManager(), eventBus);
            bridge.register();
        } catch (Throwable t) {
            plugin.getLogger().warning("Failed to register ProtocolLib packet listeners: " + t.getMessage());
        }
    }
}
