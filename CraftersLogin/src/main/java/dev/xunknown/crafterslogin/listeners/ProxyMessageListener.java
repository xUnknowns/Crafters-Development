package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.util.UUID;

/**
 * Listener for plugin messages from Velocity proxy
 * Handles authentication status synchronization between proxy and backend servers
 */
public class ProxyMessageListener implements PluginMessageListener {
    private final CraftersLogin plugin;
    public static final String CHANNEL = "crafterslogin:auth";

    public ProxyMessageListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!channel.equals("crafterslogin:premium")) {
            return;
        }
        
        try {
            String data = new String(message);
            plugin.getLogger().info("Received plugin message from proxy: " + data);

            // Parse message format: "AUTH_STATUS:<player_uuid>:<authenticated>"
            if (data.startsWith("AUTH_STATUS:")) {
                String[] parts = data.split(":");
                if (parts.length >= 3) {
                    String uuidStr = parts[1];
                    boolean isAuthenticated = Boolean.parseBoolean(parts[2]);

                    UUID uuid = UUID.fromString(uuidStr);
                    
                    // Update authentication status
                    if (isAuthenticated) {
                        plugin.setAuthenticated(uuid, true);
                        plugin.getLogger().info("Player " + uuid + " authenticated via proxy");
                        
                        // If player is online, teleport to lobby spawn
                        Player onlinePlayer = plugin.getServer().getPlayer(uuid);
                        if (onlinePlayer != null && onlinePlayer.isOnline()) {
                            plugin.getSpawnManager().teleportToSpawn(onlinePlayer, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                            org.bukkit.Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(onlinePlayer, true));
                        }
                    }
                }
            }
        } catch (Exception e) {
            plugin.getLogger().warning("Failed to parse proxy message: " + e.getMessage());
        }
    }
}
