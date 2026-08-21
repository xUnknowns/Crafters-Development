package dev.xunknown.crafterslogin.hooks;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.UUID;

/**
 * FloodgateHook — Auto-login bridge for Bedrock players via Floodgate/Geyser.
 *
 * Uses pure Java Reflection to call the Floodgate API at runtime without
 * importing any Floodgate classes at compile time. This avoids classpath
 * conflicts with Floodgate's transitive dependencies (e.g., old Gson).
 *
 * If Floodgate is not installed, this hook is completely inert.
 */
public class FloodgateHook {

    private final CraftersLogin plugin;

    // Reflective references to Floodgate API — resolved lazily at runtime
    private Object floodgateApiInstance; // FloodgateApi singleton
    private Method isFloodgatePlayerMethod; // FloodgateApi#isFloodgatePlayer(UUID)

    private boolean available = false;

    public FloodgateHook(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    /**
     * Attempts to locate and cache the Floodgate API via reflection.
     * Fails silently if Floodgate is not installed.
     */
    public void initialize() {
        boolean pluginPresent = Bukkit.getPluginManager().getPlugin("floodgate") != null
                             || Bukkit.getPluginManager().getPlugin("Floodgate") != null;

        if (!pluginPresent) {
            plugin.getLogger().info("[Floodgate] Not detected. Bedrock auto-login: DISABLED.");
            return;
        }

        try {
            // Locate FloodgateApi class (relocated by Floodgate's shading)
            Class<?> apiClass = Class.forName("org.geysermc.floodgate.api.FloodgateApi");

            // Get the singleton instance: FloodgateApi.getInstance()
            Method getInstanceMethod = apiClass.getMethod("getInstance");
            this.floodgateApiInstance = getInstanceMethod.invoke(null);

            // Cache the isFloodgatePlayer(UUID) method reference
            this.isFloodgatePlayerMethod = apiClass.getMethod("isFloodgatePlayer", UUID.class);

            this.available = (floodgateApiInstance != null);

            if (available) {
                plugin.getLogger().info("[Floodgate] Hooked via reflection. Bedrock auto-login: ENABLED.");
            } else {
                plugin.getLogger().warning("[Floodgate] API instance is null. Bedrock auto-login: DISABLED.");
            }
        } catch (ClassNotFoundException e) {
            plugin.getLogger().warning("[Floodgate] FloodgateApi class not found. Bedrock auto-login: DISABLED.");
        } catch (Throwable e) {
            plugin.getLogger().warning("[Floodgate] Reflection hook failed: " + e.getMessage() + ". Bedrock auto-login: DISABLED.");
        }
    }

    /**
     * Returns true if the given UUID belongs to a Bedrock player authenticated via Floodgate.
     *
     * @param uuid The player's UUID.
     * @return true if Bedrock player, false otherwise.
     */
    public boolean isBedrockPlayer(UUID uuid) {
        if (!available || floodgateApiInstance == null || isFloodgatePlayerMethod == null) {
            return false;
        }
        try {
            Object result = isFloodgatePlayerMethod.invoke(floodgateApiInstance, uuid);
            return Boolean.TRUE.equals(result);
        } catch (Throwable e) {
            return false;
        }
    }

    /**
     * Returns true if the given Player is a Bedrock player authenticated via Floodgate.
     *
     * @param player The player.
     * @return true if Bedrock player, false otherwise.
     */
    public boolean isBedrockPlayer(Player player) {
        return isBedrockPlayer(player.getUniqueId());
    }

    /**
     * Returns whether the Floodgate integration is active and usable.
     */
    public boolean isAvailable() {
        return available;
    }
}
