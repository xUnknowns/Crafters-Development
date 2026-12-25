package dev.xunknown.crafterslogin.api;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The main developer API for CraftersLogin.
 * Provides useful methods for interacting with the authentication system.
 */
public class CraftersLoginAPI {

    private static CraftersLogin plugin;

    /**
     * Internal method used to initialize the API.
     * Do not call this from external plugins.
     */
    public static void init(CraftersLogin instance) {
        plugin = instance;
    }

    /**
     * Checks if a player is currently authenticated in this session.
     * 
     * @param player The Bukkit Player object.
     * @return true if the player has logged in or was auto-authenticated, false otherwise.
     */
    public static boolean isAuthenticated(Player player) {
        if (plugin == null) return false;
        return plugin.getSessionManager().isAuthenticated(player.getUniqueId());
    }

    /**
     * Checks if a player name is registered in the CraftersLogin database.
     * 
     * @param playerName The exact name of the player.
     * @return true if the account exists, false otherwise.
     */
    public static boolean isRegistered(String playerName) {
        if (plugin == null) return false;
        try {
            return plugin.getDatabase().getAccountByUsername(playerName).isPresent();
        } catch (java.sql.SQLException e) {
            return false;
        }
    }

    /**
     * Forces a player to bypass the login screen and become authenticated immediately.
     * Useful for integrations with other authentication systems.
     * 
     * @param player The Bukkit Player object.
     */
    public static void forceLogin(Player player) {
        if (plugin == null) return;
        
        // Authenticate locally
        plugin.getSessionManager().createSession(player.getUniqueId(), player.getAddress() != null ? player.getAddress().getAddress().getHostAddress() : "127.0.0.1");
        plugin.setAuthenticated(player.getUniqueId(), true);
        
        // Teleport to spawn if set
        plugin.getSpawnManager().teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);

        if (plugin.getSentinelBridge() != null) {
            plugin.getSentinelBridge().emitAuthUpdate(player, true);
        }

        // Call the Bukkit event for other plugins to know
        Bukkit.getPluginManager().callEvent(new PlayerLoginSuccessEvent(player, false));
    }

    /**
     * Changes a player's password programmatically.
     * 
     * @param playerName The exact name of the player.
     * @param newPassword The new raw password (will be hashed automatically).
     * @return true if the password was successfully changed, false if the player was not found.
     */
    public static boolean changePassword(String playerName, String newPassword) {
        if (plugin == null) return false;
        try {
            java.util.Optional<dev.xunknown.crafterslogin.models.PlayerAccount> accOpt = plugin.getDatabase().getAccountByUsername(playerName);
            if (accOpt.isPresent()) {
                dev.xunknown.crafterslogin.models.PlayerAccount account = accOpt.get();
                String algorithm = plugin.getConfig().getString("password.algorithm", "BCRYPT");
                int bcryptRounds = plugin.getConfig().getInt("password.bcrypt-rounds", 10);
                account.setPassword(dev.xunknown.crafterslogin.utils.PasswordUtils.hashPassword(newPassword, algorithm, bcryptRounds));
                plugin.getDatabase().updateAccount(account);
                return true;
            }
            return false;
        } catch (java.sql.SQLException e) {
            return false;
        }
    }
}
