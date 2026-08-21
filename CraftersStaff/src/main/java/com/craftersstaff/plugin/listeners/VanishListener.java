package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerJoinEvent;

public class VanishListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public VanishListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        
        // Hide vanished players from the new player
        for (Player online : plugin.getServer().getOnlinePlayers()) {
            if (plugin.getStaffManager().isVanished(online)) {
                boolean total = online.hasPermission("craftersstaff.vanish.total");
                if (total || !player.hasPermission("craftersstaff.vanish.view")) {
                    player.hidePlayer(plugin, online);
                }
            }
        }
        
        // If the joining player is vanished (persisted state), hide them from others
        // This is handled in PlayerListener.onJoin logic where it calls loadPlayer, 
        // but we need to ensure the hiding happens.
        // PlayerListener calls restoreStaffMode or loadPlayer.
        // If loadPlayer sets the set, we need to apply the hide logic.
        // But loadPlayer just updates the set in memory.
        // We need to apply the effect.
        // PlayerListener should probably call setVanished(true) instead of just adding to set?
        // Or we handle it here.
        // But here we don't know if the player IS vanished yet because loadPlayer might run after.
        // Events order is undefined.
        // Safest: PlayerListener handles the logic of applying effects on join.
        // Here we just handle hiding *others* from *me*.
    }

    @EventHandler
    public void onEntityTarget(EntityTargetEvent event) {
        if (event.getTarget() instanceof Player) {
            Player player = (Player) event.getTarget();
            if (plugin.getStaffManager().isVanished(player)) {
                if (plugin.getConfigManager().getConfig("config").getBoolean("vanish-mode.invisible-to-mobs")) {
                    event.setCancelled(true);
                }
            }
        }
    }
    
    @EventHandler
    public void onPickupItem(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            if (plugin.getStaffManager().isVanished(player)) {
                event.setCancelled(true);
            }
        }
    }
}
