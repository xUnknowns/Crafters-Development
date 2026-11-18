package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.PlayerActionsMenuManager;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.inventory.EquipmentSlot;

public class PlayerActionsListener implements Listener {

    private final PlayerActionsMenuManager menuManager;

    public PlayerActionsListener(CraftersStaffPlugin plugin) {
        this.menuManager = plugin.getPlayerActionsMenuManager();
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        // Only handle main hand interactions
        if (event.getHand() != EquipmentSlot.HAND) return;
        
        Player staff = event.getPlayer();
        
        // Check if it's a right-click on a player
        if (!(event.getRightClicked() instanceof Player)) return;
        
        Player target = (Player) event.getRightClicked();
        
        // Check if shift is held
        if (!staff.isSneaking()) return;
        
        // Check permission
        if (!staff.hasPermission("craftersstaff.players.actions")) return;
        
        // Cancel the event to prevent other interactions
        event.setCancelled(true);
        
        // Open the actions menu
        menuManager.openMenu(staff, target);
    }
}
