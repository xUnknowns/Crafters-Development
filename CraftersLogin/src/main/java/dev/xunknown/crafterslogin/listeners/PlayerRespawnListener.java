package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.SpawnType;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.Location;

public class PlayerRespawnListener implements Listener {
    
    private final CraftersLogin plugin;

    public PlayerRespawnListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerRespawn(PlayerRespawnEvent event) {
        if (plugin.getSpawnManager().hasSpawn(SpawnType.RESPAWN)) {
            Location spawnLoc = plugin.getSpawnManager().getSpawn(SpawnType.RESPAWN);
            if (spawnLoc != null) {
                event.setRespawnLocation(spawnLoc);
            }
        }
    }
}
