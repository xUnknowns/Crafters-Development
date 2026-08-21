package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerDropItemEvent;

public class PlayerDropListener implements Listener {
    private final CraftersLogin plugin;

    public PlayerDropListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (plugin.isPlayerAuthenticated(event.getPlayer())) {
            return;
        }

        if (!plugin.getConfig().getBoolean("restrictions.block-drop", true)) {
            return;
        }

        event.setCancelled(true);
    }
}
