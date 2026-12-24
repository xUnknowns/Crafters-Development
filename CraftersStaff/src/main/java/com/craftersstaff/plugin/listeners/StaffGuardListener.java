package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

/**
 * Keeps the configured staff-mode state alive after the moment it is switched on.
 *
 * <p>The core applies the loadout, the game mode and night vision once, when the member goes on
 * duty. Three things can undo that later without telling anyone: a respawn, a world switch handled
 * by an inventory plugin, or a protection plugin that cancels {@code PlayerGameModeChangeEvent} and
 * leaves the player on survival. This listener watches those three moments and asks
 * {@link com.craftersstaff.plugin.managers.StaffManager#enforceStaffState(Player)} to put the
 * configured state back.</p>
 *
 * <p>Everything runs on {@code MONITOR} and one tick later: the guard never competes with the
 * plugin that caused the change, it only corrects what is left after all of them are done.</p>
 */
public class StaffGuardListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public StaffGuardListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Catches a game mode that did not stick, either because the switch was cancelled or because
     * another plugin forced a different mode on an on-duty member.
     */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onGameModeChange(PlayerGameModeChangeEvent event) {
        Player player = event.getPlayer();
        if (plugin.getLocalState().isExitingStaffMode(player.getUniqueId())
                || !plugin.getStaffManager().isInStaffMode(player)) {
            return;
        }
        GameMode expected = plugin.getStaffManager().staffGameMode();
        if (expected == null || event.getNewGameMode() == expected) {
            return;
        }
        ConsoleUtil.debug(plugin, "Game mode for " + player.getName() + " changed to "
                + event.getNewGameMode() + " while on duty; restoring " + expected + ".");
        enforceLater(player);
    }

    /** A respawn resets flight and, on some setups, the mode the player comes back in. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        enforceLater(event.getPlayer());
    }

    /** World switches are where inventory plugins rebuild the player; the state goes back after. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onChangedWorld(PlayerChangedWorldEvent event) {
        enforceLater(event.getPlayer());
    }

    private void enforceLater(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        if (!plugin.getStaffManager().isInStaffMode(player)) {
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> plugin.getStaffManager().enforceStaffState(player));
    }
}