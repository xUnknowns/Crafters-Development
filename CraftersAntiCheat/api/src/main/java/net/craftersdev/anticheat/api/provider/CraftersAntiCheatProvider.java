package net.craftersdev.anticheat.api.provider;

import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Static registry that provides third-party plugins with access to the
 * currently running {@link CraftersAntiCheat} implementation.
 * <p>
 * The instance is registered by the internal anti-cheat plugin during its
 * own enable phase. External code must therefore only call
 * {@link #getInstance()} after the anti-cheat plugin is confirmed enabled.
 *
 * <pre>{@code
 * Plugin anticheat = Bukkit.getPluginManager().getPlugin("CraftersAntiCheat");
 * if (anticheat != null && anticheat.isEnabled()) {
 *     CraftersAntiCheat api = CraftersAntiCheatProvider.getInstance();
 *     // use api...
 * }
 * }</pre>
 */
public final class CraftersAntiCheatProvider {

    @Nullable
    private static CraftersAntiCheat instance;

    private CraftersAntiCheatProvider() {
        throw new AssertionError("Singleton class, do not instantiate.");
    }

    /**
     * Retrieves the currently active anti-cheat API instance.
     *
     * @return the registered {@link CraftersAntiCheat} instance
     * @throws IllegalStateException if the anti-cheat has not been initialised yet
     */
    @NotNull
    public static CraftersAntiCheat getInstance() {
        if (instance == null) {
            throw new IllegalStateException(
                    "CraftersAntiCheat API is not available. Make sure the plugin is enabled and loaded.");
        }
        return instance;
    }

    /**
     * Registers the active anti-cheat implementation.
     * <p>
     * <b>This method is for internal use only</b> and should be called exactly once
     * by the anti-cheat plugin itself during its enable lifecycle.
     *
     * @param instance the implementation instance (may be {@code null} to clear)
     */
    @ApiStatus.Internal
    public static void setInstance(@Nullable CraftersAntiCheat instance) {
        CraftersAntiCheatProvider.instance = instance;
    }

    /**
     * @return {@code true} if a {@link CraftersAntiCheat} implementation has been registered
     */
    public static boolean isAvailable() {
        return instance != null;
    }
}
