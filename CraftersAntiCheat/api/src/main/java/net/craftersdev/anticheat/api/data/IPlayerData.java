package net.craftersdev.anticheat.api.data;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.Severity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.UUID;

/**
 * Holds all per-player anti-cheat state that is exposed through the public API.
 * <p>
 * Implementations are expected to be thread-safe and updated in real time
 * by the core anti-cheat engine as checks run.
 */
public interface IPlayerData {

    /**
     * @return the Minecraft UUID of the associated player
     */
    @NotNull
    UUID getUuid();

    /**
     * @return the last-known username of the player
     */
    @NotNull
    String getName();

    /**
     * Returns the current trust score in the range [0.0, 100.0].
     * <ul>
     *   <li>100.0 → fully trusted player</li>
     *   <li>50.0  → neutral / undetermined</li>
     *   <li>0.0   → highly suspicious</li>
     * </ul>
     *
     * @return the trust score
     */
    double getTrustScore();

    /**
     * Updates the trust score, clamped to the [0.0, 100.0] range.
     *
     * @param score the new trust score
     */
    void setTrustScore(double score);

    /**
     * @return a map of violation counts grouped by {@link CheckCategory}
     */
    @NotNull
    Map<CheckCategory, Integer> getViolationsByCategory();

    /**
     * @return total number of violations recorded against this player (lifetime)
     */
    int getTotalViolations();

    /**
     * @return the most recent ping measurement in milliseconds (based on keep-alive)
     */
    int getPing();

    /**
     * Updates the stored ping measurement for this player.
     *
     * @param ping non-negative ping in milliseconds
     */
    void setPing(int ping);

    /**
     * @return epoch millis of the last time this player was flagged, or {@code 0} if never
     */
    long getLastFlagTime();

    /**
     * @return the check name of the last flag, or an empty string if never flagged
     */
    @NotNull
    String getLastFlagCheck();

    /**
     * @return the full snapshot of the last flag, or {@code null} if the player has never been flagged
     */
    @Nullable
    ViolationBufferEntry getLastFlag();

    /**
     * Records a new flag against this player.
     * Implementations are responsible for firing the corresponding Bukkit event,
     * updating violation counters, and adjusting the trust score.
     *
     * @param checkName      name of the check that triggered the flag
     * @param category       category of the check
     * @param violationLevel numeric intensity of this single flag (&gt;= 0)
     * @param trustImpact    signed delta to apply to the trust score (usually negative)
     * @param severity       pre-computed severity (may be validated against violationLevel)
     * @param details        optional diagnostic metadata keyed by name
     */
    void flag(@NotNull String checkName,
              @NotNull CheckCategory category,
              double violationLevel,
              double trustImpact,
              @NotNull Severity severity,
              @Nullable Map<String, Object> details);

    /**
     * Clears all stored violations, resets the last flag reference, and restores
     * the trust score to its neutral default (typically 100.0).
     */
    void resetViolations();
}
