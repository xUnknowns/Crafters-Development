package com.craftersstaff.api;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Public API for CraftersStaff
 * Allows other plugins to interact with the staff system.
 */
public class CraftersStaffAPI {

    /**
     * Checks if a player is currently in staff mode.
     *
     * @param uuid The UUID of the player
     * @return true if the player is in staff mode, false otherwise
     */
    public static boolean isStaffMode(UUID uuid) {
        CraftersStaffPlugin plugin = CraftersStaffPlugin.getInstance();
        if (plugin == null || plugin.getStaffManager() == null) return false;
        Player player = plugin.getServer().getPlayer(uuid);
        if (player == null) return false;
        return plugin.getStaffManager().isInStaffMode(player);
    }

    /**
     * Checks if a player is currently vanished.
     *
     * @param uuid The UUID of the player
     * @return true if vanished, false otherwise
     */
    public static boolean isVanished(UUID uuid) {
        CraftersStaffPlugin plugin = CraftersStaffPlugin.getInstance();
        if (plugin == null || plugin.getStaffManager() == null) return false;
        Player player = plugin.getServer().getPlayer(uuid);
        if (player == null) return false;
        return plugin.getStaffManager().isVanished(player);
    }

    /**
     * Checks if a player is currently frozen.
     *
     * @param uuid The UUID of the player
     * @return true if frozen, false otherwise
     */
    public static boolean isFrozen(UUID uuid) {
        CraftersStaffPlugin plugin = CraftersStaffPlugin.getInstance();
        if (plugin == null || plugin.getStaffManager() == null) return false;
        Player player = plugin.getServer().getPlayer(uuid);
        if (player == null) return false;
        return plugin.getStaffManager().isFrozen(player);
    }

    /**
     * Sends a network-wide alert to all staff members.
     *
     * @param message The formatted message to broadcast
     */
    public static void sendNetworkAlert(String message) {
        CraftersStaffPlugin plugin = CraftersStaffPlugin.getInstance();
        if (plugin == null || plugin.getStaffNetworkMessageListener() == null) return;
        plugin.getStaffNetworkMessageListener().sendStaffBroadcast("craftersstaff.use", message, true);
    }
}
