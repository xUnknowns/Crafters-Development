package dev.xunknown.crafterslogin.hooks;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.RegisteredServiceProvider;

/**
 * CraftersStaffSynergyHook — Integration bridge from CraftersLogin to the CraftersStaff Synergy API.
 *
 * <p>This class uses Bukkit's ServicesManager to locate the CraftersStaff API at runtime,
 * so CraftersLogin does NOT need a compile-time dependency on CraftersStaff's JAR.
 * The only shared contract is the fully-qualified name of the API interface.</p>
 *
 * <h3>Setup in CraftersLogin config.yml</h3>
 * <pre>
 * synergy:
 *   enabled: true
 *   craftersstaff-secret: "YOUR_SHARED_SECRET_HERE"
 * </pre>
 *
 * <p>The value of {@code craftersstaff-secret} MUST match the {@code synergy.secret-key}
 * configured in CraftersStaff's {@code config.yml}.</p>
 */
public class CraftersStaffSynergyHook {

    private final String secretKey;
    private boolean available = false;

    // We use the fully-qualified interface name to avoid a hard compile dependency.
    // CraftersLogin references this class as a soft-depend, so this will gracefully
    // fall back to a no-op if CraftersStaff is absent.
    private static final String API_CLASS = "com.craftersstaff.api.synergy.CraftersStaffSynergyAPI";

    public CraftersStaffSynergyHook(String secretKey) {
        this.secretKey = secretKey;
        detectAvailability();
    }

    /**
     * Checks at startup whether CraftersStaff is loaded and has exposed the Synergy API.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void detectAvailability() {
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            RegisteredServiceProvider<?> provider = Bukkit.getServicesManager().getRegistration(
                // noinspection unchecked
                (Class<Object>) apiClass
            );
            available = provider != null;
        } catch (ClassNotFoundException ignored) {
            // CraftersStaff is not on the classpath — soft-depend, so this is expected.
        }

        if (available) {
            Bukkit.getLogger().info("[CraftersLogin] Crafters Synergy: CraftersStaff detected — inter-plugin bridge active.");
        } else {
            Bukkit.getLogger().info("[CraftersLogin] Crafters Synergy: CraftersStaff not detected — bridge disabled.");
        }
    }

    /**
     * Returns whether the Synergy bridge is usable (CraftersStaff is installed and has the API registered).
     */
    public boolean isAvailable() {
        return available;
    }

    /**
     * Enables Staff Mode for the given player via CraftersStaff.
     * Must be called from the main server thread.
     *
     * @param player The player to put into Staff Mode.
     */
    public void enableStaffMode(Player player) {
        invokeSetStaffMode(player, true);
    }

    /**
     * Disables Staff Mode for the given player via CraftersStaff.
     * Must be called from the main server thread.
     *
     * @param player The player to remove from Staff Mode.
     */
    public void disableStaffMode(Player player) {
        invokeSetStaffMode(player, false);
    }

    /**
     * Enables Vanish for the given player via CraftersStaff.
     * Must be called from the main server thread.
     *
     * @param player The player to vanish.
     */
    public void enableVanish(Player player) {
        invokeSetVanish(player, true);
    }

    /**
     * Disables Vanish for the given player via CraftersStaff.
     * Must be called from the main server thread.
     *
     * @param player The player to reveal.
     */
    public void disableVanish(Player player) {
        invokeSetVanish(player, false);
    }

    /**
     * Checks whether the given player is currently in Staff Mode.
     * Returns {@code false} if CraftersStaff is not available.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public boolean isStaffModeActive(Player player) {
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            RegisteredServiceProvider<?> provider = Bukkit.getServicesManager().getRegistration(
                (Class<Object>) apiClass
            );
            if (provider == null) return false;

            Object api = provider.getProvider();
            return (boolean) apiClass
                .getMethod("isStaffModeActive", Player.class)
                .invoke(api, player);
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Checks whether the given player is currently vanished.
     * Returns {@code false} if CraftersStaff is not available.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public boolean isVanishActive(Player player) {
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            RegisteredServiceProvider<?> provider = Bukkit.getServicesManager().getRegistration(
                (Class<Object>) apiClass
            );
            if (provider == null) return false;

            Object api = provider.getProvider();
            return (boolean) apiClass
                .getMethod("isVanishActive", Player.class)
                .invoke(api, player);
        } catch (Exception e) {
            return false;
        }
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void invokeSetStaffMode(Player player, boolean enable) {
        if (!available) return;
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            RegisteredServiceProvider<?> provider = Bukkit.getServicesManager().getRegistration(
                (Class<Object>) apiClass
            );
            if (provider == null) return;

            Object api = provider.getProvider();
            apiClass.getMethod("setStaffMode", String.class, Player.class, boolean.class)
                    .invoke(api, secretKey, player, enable);
        } catch (Exception e) {
            Bukkit.getLogger().warning("[CraftersLogin] Crafters Synergy error during setStaffMode: " + e.getMessage());
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void invokeSetVanish(Player player, boolean enable) {
        if (!available) return;
        try {
            Class<?> apiClass = Class.forName(API_CLASS);
            RegisteredServiceProvider<?> provider = Bukkit.getServicesManager().getRegistration(
                (Class<Object>) apiClass
            );
            if (provider == null) return;

            Object api = provider.getProvider();
            apiClass.getMethod("setVanish", String.class, Player.class, boolean.class)
                    .invoke(api, secretKey, player, enable);
        } catch (Exception e) {
            Bukkit.getLogger().warning("[CraftersLogin] Crafters Synergy error during setVanish: " + e.getMessage());
        }
    }
}
