package net.craftersdev.anticheat.api.check;

import org.jetbrains.annotations.NotNull;

/**
 * Public contract for every anti-cheat check.
 * Exposes metadata and the mutable state (enabled flag, buffer) that
 * third-party integrations may query or toggle.
 */
public interface ICheck {

    /**
     * @return the unique name of this check (matches {@link CheckInfo#name()})
     */
    @NotNull
    String getName();

    /**
     * @return the category this check belongs to
     */
    @NotNull
    CheckCategory getCategory();

    /**
     * @return the human-readable description, may be empty
     */
    @NotNull
    String getDescription();

    /**
     * @return whether this check is currently actively analyzing players
     */
    boolean isEnabled();

    /**
     * Enables or disables this check at runtime.
     *
     * @param enabled {@code true} to activate, {@code false} to deactivate
     */
    void setEnabled(boolean enabled);

    /**
     * Returns the current buffer value.
     * The buffer is a per-check accumulator that grows on suspicious patterns
     * and decays over time, used to avoid false positives from noise.
     *
     * @return the current buffer level (0 means fully clean)
     */
    double getBuffer();

    /**
     * Resets the check's internal buffer to zero.
     * Useful when clearing a player's violations or forcing a clean state.
     */
    void resetBuffer();
}
