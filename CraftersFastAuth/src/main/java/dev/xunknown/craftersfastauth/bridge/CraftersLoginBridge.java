package dev.xunknown.craftersfastauth.bridge;

/*
 * CraftersFastAuth — Bridge to CraftersLogin API
 * Uses reflection so CraftersFastAuth does not require CraftersLogin at compile time.
 */

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Talks to CraftersLogin using reflection.
 * This allows CraftersFastAuth to work even if CraftersLogin is absent at compile time.
 */
public class CraftersLoginBridge {

    private final Logger logger;
    private Plugin craftersLoginPlugin;

    // Cached reflection handles
    private Method getDatabaseMethod;
    private Method getAccountByUsernameMethod;
    private Method isPremiumMethod;
    private Method getSessionManagerMethod;
    private Method createSessionMethod;
    private Method setAuthenticatedMethod;
    private Method getMessageManagerMethod;
    private Method getMessageNoPrefixMethod;

    private boolean available = false;

    public CraftersLoginBridge(Logger logger) {
        this.logger = logger;
    }

    /**
     * Try to connect to the CraftersLogin plugin and cache reflection handles.
     * @return true if CraftersLogin was found and is usable.
     */
    public boolean initialize() {
        craftersLoginPlugin = Bukkit.getPluginManager().getPlugin("CraftersLogin");
        if (craftersLoginPlugin == null) {
            logger.warning("[Bridge] CraftersLogin not found. Premium auto-login will not work.");
            return false;
        }

        try {
            Class<?> pluginClass = craftersLoginPlugin.getClass();

            // getDatabase()
            getDatabaseMethod = pluginClass.getMethod("getDatabase");
            Object database = getDatabaseMethod.invoke(craftersLoginPlugin);

            // database.getAccountByUsername(String)
            getAccountByUsernameMethod = database.getClass().getMethod("getAccountByUsername", String.class);

            // account.isPremium() — retrieved dynamically per-call
            // We locate the method name here to validate it exists
            Object sampleOpt = getAccountByUsernameMethod.invoke(database, "__test__");
            if (sampleOpt instanceof Optional && ((Optional<?>) sampleOpt).isPresent()) {
                isPremiumMethod = ((Optional<?>) sampleOpt).get().getClass().getMethod("isPremium");
            } else {
                // Find isPremium on the expected PlayerAccount class
                Class<?> accountClass = Class.forName("dev.xunknown.crafterslogin.models.PlayerAccount",
                        true, craftersLoginPlugin.getClass().getClassLoader());
                isPremiumMethod = accountClass.getMethod("isPremium");
            }

            // getSessionManager()
            getSessionManagerMethod = pluginClass.getMethod("getSessionManager");
            Object sessionManager = getSessionManagerMethod.invoke(craftersLoginPlugin);

            // sessionManager.createSession(UUID, String)
            createSessionMethod = sessionManager.getClass().getMethod("createSession", UUID.class, String.class);

            // plugin.setAuthenticated(UUID, boolean)
            setAuthenticatedMethod = pluginClass.getMethod("setAuthenticated", UUID.class, boolean.class);

            // getMessageManager()
            getMessageManagerMethod = pluginClass.getMethod("getMessageManager");
            Object msgManager = getMessageManagerMethod.invoke(craftersLoginPlugin);

            // messageManager.getMessageNoPrefix(String)
            getMessageNoPrefixMethod = msgManager.getClass().getMethod("getMessageNoPrefix", String.class);

            available = true;
            logger.info("[Bridge] CraftersLogin bridge initialized successfully.");
            return true;

        } catch (Exception e) {
            logger.warning("[Bridge] Failed to initialize CraftersLogin bridge: " + e.getClass().getSimpleName()
                    + " - " + e.getMessage());
            available = false;
            return false;
        }
    }

    /** @return true if a player has a CraftersLogin account AND it is marked premium */
    public boolean isRegisteredAndPremium(String playerName) {
        if (!available) return false;
        try {
            Object database = getDatabaseMethod.invoke(craftersLoginPlugin);
            Optional<?> accountOpt = (Optional<?>) getAccountByUsernameMethod.invoke(database, playerName);
            if (accountOpt.isEmpty()) return false;
            return (boolean) isPremiumMethod.invoke(accountOpt.get());
        } catch (Exception e) {
            logger.warning("[Bridge] isRegisteredAndPremium error: " + e.getMessage());
            return false;
        }
    }

    /** @return true if the player has any account in CraftersLogin (premium or not) */
    public boolean isRegistered(String playerName) {
        if (!available) return false;
        try {
            Object database = getDatabaseMethod.invoke(craftersLoginPlugin);
            Optional<?> accountOpt = (Optional<?>) getAccountByUsernameMethod.invoke(database, playerName);
            return accountOpt.isPresent();
        } catch (Exception e) {
            logger.warning("[Bridge] isRegistered error: " + e.getMessage());
            return false;
        }
    }

    /**
     * Force-login the player in CraftersLogin, bypassing password check.
     * Called after Mojang confirms the player's premium session.
     */
    public void forceLogin(Player player) {
        if (!available) return;
        try {
            String ip = player.getAddress() != null
                    ? player.getAddress().getAddress().getHostAddress()
                    : "127.0.0.1";

            // Create session (marks player as needing no further auth)
            Object sessionManager = getSessionManagerMethod.invoke(craftersLoginPlugin);
            createSessionMethod.invoke(sessionManager, player.getUniqueId(), ip);

            // Mark as authenticated
            setAuthenticatedMethod.invoke(craftersLoginPlugin, player.getUniqueId(), true);

            // Send auto-login message
            try {
                Object msgManager = getMessageManagerMethod.invoke(craftersLoginPlugin);
                String msg = (String) getMessageNoPrefixMethod.invoke(msgManager, "premium.auto-login");
                if (msg != null && !msg.isEmpty()) {
                    player.sendMessage(msg);
                }
            } catch (Exception ignored) {
                // message is optional
            }

            logger.info("[Bridge] Force-logged-in premium player: " + player.getName());

        } catch (Exception e) {
            logger.warning("[Bridge] forceLogin error for " + player.getName() + ": " + e.getMessage());
        }
    }

    public boolean isAvailable() {
        return available;
    }
}
