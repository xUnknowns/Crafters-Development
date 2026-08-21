package com.craftersstaff.api.synergy;

import org.bukkit.entity.Player;

/**
 * CraftersStaffSynergyAPI — Public inter-plugin API for Crafters Development products.
 *
 * Allows trusted plugins (such as CraftersLogin) to programmatically control
 * Staff Mode and Vanish states in a secure, authenticated manner using a
 * shared secret key configured in CraftersStaff's config.yml.
 *
 * Usage from an external plugin:
 * <pre>
 *   RegisteredServiceProvider&lt;CraftersStaffSynergyAPI&gt; provider =
 *       Bukkit.getServicesManager().getRegistration(CraftersStaffSynergyAPI.class);
 *   if (provider != null) {
 *       CraftersStaffSynergyAPI api = provider.getProvider();
 *       api.setStaffMode(mySecretKey, player, true);
 *   }
 * </pre>
 */
public interface CraftersStaffSynergyAPI {

    /**
     * Validates whether the supplied secret matches the one configured in CraftersStaff.
     *
     * @param secretKey The secret key to validate.
     * @return {@code true} if the secret is valid and Synergy is enabled; {@code false} otherwise.
     */
    boolean validateSecret(String secretKey);

    /**
     * Enables or disables Staff Mode for the given player.
     *
     * <p>This method must be called from the main server thread.</p>
     *
     * @param secretKey The shared secret key for authentication.
     * @param player    The online player whose Staff Mode should be toggled.
     * @param enable    {@code true} to enable Staff Mode, {@code false} to disable it.
     * @return {@code true} if the operation was performed successfully; {@code false} if
     *         the secret is invalid, or the player is null/offline.
     */
    boolean setStaffMode(String secretKey, Player player, boolean enable);

    /**
     * Enables or disables Vanish for the given player.
     *
     * <p>This method must be called from the main server thread.</p>
     *
     * @param secretKey The shared secret key for authentication.
     * @param player    The online player whose Vanish state should be toggled.
     * @param enable    {@code true} to vanish the player, {@code false} to reveal them.
     * @return {@code true} if the operation was performed successfully; {@code false} if
     *         the secret is invalid, or the player is null/offline.
     */
    boolean setVanish(String secretKey, Player player, boolean enable);

    /**
     * Checks whether the given player currently has Staff Mode active.
     *
     * @param player The player to query.
     * @return {@code true} if the player is in Staff Mode; {@code false} otherwise.
     */
    boolean isStaffModeActive(Player player);

    /**
     * Checks whether the given player is currently vanished.
     *
     * @param player The player to query.
     * @return {@code true} if the player is vanished; {@code false} otherwise.
     */
    boolean isVanishActive(Player player);
}
