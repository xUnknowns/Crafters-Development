package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class FreezeListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public FreezeListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        if (plugin.getStaffManager().isFrozen(event.getPlayer())) {
            // Lock position and rotation (camera)
            // Allow small changes if sneaking? No, user wanted camera lock.
            // setTo(getFrom) locks everything.
            if (event.getFrom().getX() != event.getTo().getX() ||
                event.getFrom().getY() != event.getTo().getY() ||
                event.getFrom().getZ() != event.getTo().getZ() ||
                event.getFrom().getYaw() != event.getTo().getYaw() ||
                event.getFrom().getPitch() != event.getTo().getPitch()) {
                
                event.setTo(event.getFrom());
            }
        }
    }
    
    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (plugin.getStaffManager().isFrozen(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (plugin.getStaffManager().isFrozen(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (plugin.getStaffManager().isFrozen(event.getPlayer())) {
            event.setCancelled(true);
        }
    }
    
    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof org.bukkit.entity.Player) {
            if (plugin.getStaffManager().isFrozen((org.bukkit.entity.Player) event.getEntity())) {
                event.setCancelled(true); // Prevent taking damage
            }
        }
    }
    
    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof org.bukkit.entity.Player) {
            if (plugin.getStaffManager().isFrozen((org.bukkit.entity.Player) event.getDamager())) {
                event.setCancelled(true); // Prevent dealing damage
                event.getDamager().sendMessage(plugin.getConfigManager().getMessage("freeze.attempt-attack"));
            }
        }
    }
    
    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        if (plugin.getStaffManager().isFrozen(event.getPlayer())) {
            // Block all commands
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.getConfigManager().getMessage("freeze.attempt-command"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        // Remove staff from chat if they are chatting with this player
        plugin.getStaffManager().removeStaffChatTargetForTarget(event.getPlayer().getUniqueId());

        if (plugin.getStaffManager().isFrozen(event.getPlayer())) {
            String playerName = event.getPlayer().getName();
            String playerUuid = event.getPlayer().getUniqueId().toString();
            
            plugin.getDatabaseManager().logAction(playerUuid, playerName, "FREEZE_LOGOUT", "Player logged out while frozen");
            
            // Clean up freeze state immediately
            plugin.getStaffManager().removeFrozenPlayer(event.getPlayer());
            
            // Ban on quit - execute from console on next tick to ensure it works
            if (plugin.getConfigManager().getConfig("config").getBoolean("features.freeze.ban-on-quit.enabled", true)) {
                String command = plugin.getConfigManager().getConfig("config").getString("features.freeze.ban-on-quit.command", "ban %player% 10d Evasion de Sancion");
                if (command != null && !command.isEmpty()) {
                    String finalCommand = command.replace("%player_name%", playerName);
                    org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                        org.bukkit.Bukkit.dispatchCommand(org.bukkit.Bukkit.getConsoleSender(), finalCommand);
                        plugin.getLogger().info("Executed ban command for frozen player " + playerName + ": " + finalCommand);
                    });
                }
            }
        }
    }
}

