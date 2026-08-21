package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;

public class InventoryListener implements Listener {
    private final CraftersLogin plugin;

    public InventoryListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (!plugin.getConfig().getBoolean("restrictions.block-inventory", true)) {
            return;
        }

        if (!(event.getPlayer() instanceof org.bukkit.entity.Player player)) {
            return;
        }

        if (plugin.isPlayerAuthenticated(player)) {
            return;
        }

        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!plugin.getConfig().getBoolean("restrictions.block-inventory", true)) {
            return;
        }

        if (!(event.getWhoClicked() instanceof org.bukkit.entity.Player player)) {
            return;
        }

        if (plugin.isPlayerAuthenticated(player)) {
            return;
        }

        event.setCancelled(true);
    }
}
