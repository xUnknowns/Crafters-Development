package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.managers.StaffManager;
import com.google.inject.Inject;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.plugin.java.JavaPlugin;

public class MultiverseListener implements Listener {

    private final StaffManager staffManager;
    private final JavaPlugin plugin;

    @Inject
    public MultiverseListener(StaffManager staffManager, JavaPlugin plugin) {
        this.staffManager = staffManager;
        this.plugin = plugin;
    }

    /**
     * Intercepta el cambio de mundo con EventPriority.HIGHEST
     * Esto asegura que nuestro plugin aplique los estados del staff
     * DESPUES de que Multiverse-Inventories o similares hagan sus reemplazos.
     */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerChangedWorld(PlayerChangedWorldEvent event) {
        Player player = event.getPlayer();

        // Si el jugador esta en StaffMode o Vanish, re-aplicamos el estado
        boolean inStaffMode = staffManager.isInStaffMode(player);
        boolean isVanished = staffManager.isVanished(player);
        boolean isFlying = player.isFlying(); // Salvamos el estado de vuelo

        if (inStaffMode || isVanished) {
            // Diferimos la aplicacion 1 tick para sobreescribir las limpiezas de otros plugins
            Bukkit.getScheduler().runTask(plugin, () -> {
                if (inStaffMode) {
                    staffManager.giveStaffItems(player);
                    player.setAllowFlight(true);
                    player.setFlying(isFlying);
                }
                
                if (isVanished) {
                    staffManager.setVanished(player, true, true);
                }
            });
        }
    }
}
