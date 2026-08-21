package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent;
import dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook;
import dev.xunknown.crafterslogin.hooks.SynergyStateStore;
import dev.xunknown.crafterslogin.hooks.SynergyStateStore.StaffState;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

/**
 * SynergyRestoreListener — Restores CraftersStaff states after successful authentication.
 *
 * When a player successfully authenticates (via {@link PlayerLoginSuccessEvent}),
 * this listener checks whether their StaffMode or Vanish was temporarily suspended during
 * the login phase. If so, it re-enables those states via the Crafters Synergy API.
 *
 * If a player disconnects before authenticating, the pending restore entry is cleaned up.
 */
public class SynergyRestoreListener implements Listener {

    private final CraftersLogin plugin;

    public SynergyRestoreListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onLoginSuccess(PlayerLoginSuccessEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        CraftersStaffSynergyHook synergy = plugin.getSynergyHook();
        if (synergy == null || !synergy.isAvailable()) return;

        SynergyStateStore store = plugin.getSynergyStateStore();
        StaffState state = store.getAndRemove(uuid);

        if (state == null || !state.needsRestore()) return;

        // Restore on main thread — Synergy API is not async-safe
        plugin.getServer().getScheduler().runTask(plugin, () -> {
            if (!player.isOnline()) return;

            if (state.wasStaffMode) {
                synergy.enableStaffMode(player);
                plugin.getLogger().info("[Crafters Synergy] Restored Staff Mode for " + player.getName() + " post-authentication.");
            }

            if (state.wasVanished) {
                synergy.enableVanish(player);
                plugin.getLogger().info("[Crafters Synergy] Restored Vanish for " + player.getName() + " post-authentication.");
            }
        });
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Clean up any pending restore entry if the player disconnected before authenticating.
        plugin.getSynergyStateStore().remove(event.getPlayer().getUniqueId());
    }
}
