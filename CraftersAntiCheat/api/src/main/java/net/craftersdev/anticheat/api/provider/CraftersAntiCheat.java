package net.craftersdev.anticheat.api.provider;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.ICheck;
import net.craftersdev.anticheat.api.data.IPlayerData;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Unmodifiable;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

/**
 * Primary public-facing API surface of CraftersAntiCheat.
 * <p>
 * Third-party plugins should retrieve the active instance through
 * {@link CraftersAntiCheatProvider#getInstance()} after making sure the
 * anti-cheat plugin has been fully enabled (e.g. on
 * {@link org.bukkit.event.server.PluginEnableEvent}).
 */
public interface CraftersAntiCheat {

    /**
     * Looks up the stored anti-cheat data for the given player UUID.
     *
     * @param uuid the player's unique id
     * @return the player's anti-cheat data, or {@code null} if the player is offline
     *         and no cached state is available
     */
    @Nullable
    IPlayerData getPlayerData(@NotNull UUID uuid);

    /**
     * Shortcut for reading the trust score of an offline or online player.
     *
     * @param uuid the player's unique id
     * @return the trust score in [0.0, 100.0], or {@code 100.0} if no data is available
     */
    double getTrustScore(@NotNull UUID uuid);

    /**
     * Returns the number of violations accumulated in a specific category.
     *
     * @param uuid     the player's unique id
     * @param category the category to count violations for
     * @return the number of violations in that category (0 if unknown player)
     */
    int getViolations(@NotNull UUID uuid, @NotNull CheckCategory category);

    /**
     * Returns the total number of violations (across every category) for a player.
     *
     * @param uuid the player's unique id
     * @return lifetime violation count, or 0 if unknown
     */
    int getTotalViolations(@NotNull UUID uuid);

    /**
     * Returns a human-readable status string summarising the player's state.
     * <p>
     * The exact format is implementation-dependent but typical values are:
     * {@code "CLEAN"}, {@code "WATCHING"}, {@code "FLAGGED"}, {@code "PUNISHED"}.
     *
     * @param uuid the player's unique id
     * @return short upper-case status tag (never {@code null})
     */
    @NotNull
    String getStatus(@NotNull UUID uuid);

    /**
     * @param uuid the player's unique id
     * @return {@code true} if the player has accumulated at least one non-expired violation
     */
    boolean isFlagged(@NotNull UUID uuid);

    /**
     * @return an unmodifiable collection of every currently registered check
     */
    @NotNull
    @Unmodifiable
    Collection<ICheck> getChecks();

    /**
     * Looks up a specific check by its unique name (case-sensitive).
     *
     * @param name the check name as defined by {@link net.craftersdev.anticheat.api.check.CheckInfo#name()}
     * @return the check, or an empty optional if no match was found
     */
    @NotNull
    Optional<ICheck> getCheck(@NotNull String name);

    /**
     * Reloads the anti-cheat configuration, check toggles, and any cached language/message files
     * from disk. Running checks are reset gracefully.
     */
    void reload();
}
