package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;

public class PlayerPickupListener implements Listener {
    private final CraftersLogin plugin;

    public PlayerPickupListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }

        if (plugin.isPlayerAuthenticated(player)) {
            return;
        }

        if (!plugin.getConfig().getBoolean("restrictions.block-pickup", true)) {
            return;
        }

        event.setCancelled(true);
    }
}
