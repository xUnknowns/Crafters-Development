package com.craftersstaff.api.synergy;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.StaffManager;
import org.bukkit.entity.Player;

/**
 * CraftersStaffSynergyManager — Implementation of {@link CraftersStaffSynergyAPI}.
 *
 * Registered in Bukkit's ServicesManager during onEnable so that external
 * Crafters Development products can discover and consume it without a direct
 * compile-time dependency on CraftersStaff's internals.
 */
public class CraftersStaffSynergyManager implements CraftersStaffSynergyAPI {

    private static final String DEFAULT_KEY = "CHANGE_THIS_SECRET_KEY_CRAFTERS_DEVELOPMENT_2026";

    private final CraftersStaffPlugin plugin;

    public CraftersStaffSynergyManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    // -------------------------------------------------------------------------
    // Secret validation
    // -------------------------------------------------------------------------

    @Override
    public boolean validateSecret(String secretKey) {
        if (!plugin.getConfigManager().getConfig("config").getBoolean("synergy.enabled", true)) {
            plugin.getLogger().warning("[Crafters Synergy] Access denied: The Synergy module is disabled in config.yml.");
            return false;
        }

        String configured = plugin.getConfigManager().getConfig("config").getString("synergy.secret-key", "");

        if (configured == null || configured.isBlank() || configured.equals(DEFAULT_KEY)) {
            plugin.getLogger().severe(
                "[Crafters Synergy] SECURITY WARNING: The default 'secret-key' has not been changed in config.yml. " +
                "Synergy API calls are blocked until you set a custom key."
            );
            return false;
        }

        boolean valid = configured.equals(secretKey);
        if (!valid) {
            plugin.getLogger().warning("[Crafters Synergy] Invalid secret key supplied — API call rejected.");
        }
        return valid;
    }

    // -------------------------------------------------------------------------
    // Staff Mode control
    // -------------------------------------------------------------------------

    @Override
    public boolean setStaffMode(String secretKey, Player player, boolean enable) {
        if (!validateSecret(secretKey)) return false;

        if (player == null || !player.isOnline()) {
            plugin.getLogger().warning("[Crafters Synergy] setStaffMode called with null/offline player.");
            return false;
        }

        StaffManager staffManager = plugin.getStaffManager();

        if (enable) {
            staffManager.enableStaffMode(player);
        } else {
            staffManager.disableStaffMode(player);
        }

        plugin.getLogger().info(
            "[Crafters Synergy] Staff Mode " + (enable ? "ENABLED" : "DISABLED") +
            " for " + player.getName() + " via Synergy API."
        );
        return true;
    }

    // -------------------------------------------------------------------------
    // Vanish control
    // -------------------------------------------------------------------------

    @Override
    public boolean setVanish(String secretKey, Player player, boolean enable) {
        if (!validateSecret(secretKey)) return false;

        if (player == null || !player.isOnline()) {
            plugin.getLogger().warning("[Crafters Synergy] setVanish called with null/offline player.");
            return false;
        }

        StaffManager staffManager = plugin.getStaffManager();
        // setVanished(player, enabled) is the public one-param overload in StaffManager
        staffManager.setVanished(player, enable);

        plugin.getLogger().info(
            "[Crafters Synergy] Vanish " + (enable ? "ENABLED" : "DISABLED") +
            " for " + player.getName() + " via Synergy API."
        );
        return true;
    }

    // -------------------------------------------------------------------------
    // State queries (no secret required — read-only)
    // -------------------------------------------------------------------------

    @Override
    public boolean isStaffModeActive(Player player) {
        if (player == null) return false;
        return plugin.getStaffManager().isInStaffMode(player);
    }

    @Override
    public boolean isVanishActive(Player player) {
        if (player == null) return false;
        return plugin.getStaffManager().isVanished(player);
    }
}
