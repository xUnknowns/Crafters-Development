package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerQuitListener implements Listener {
    private final CraftersLogin plugin;

    public PlayerQuitListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        org.bukkit.entity.Player player = event.getPlayer();
        // Clear local session and auth state
        plugin.getSessionManager().removeSession(player.getUniqueId());
        plugin.removeAuthenticated(player.getUniqueId());
        plugin.clearPremiumAuthentication(player.getUniqueId());
        plugin.clearPremiumAuthenticationByName(player.getName());
        plugin.getSignLoginManager().cleanup(player.getUniqueId());
        if (plugin.getSentinelBridge() != null) {
            plugin.getSentinelBridge().emitPlayerQuit(player.getUniqueId());
        }

        // Notify proxy to clear network session
        if (plugin.getConfig().getBoolean("network-sessions.enabled", true)) {
            plugin.getProxyMessagingManager().sendSessionClear(player);
        }
    }
}
