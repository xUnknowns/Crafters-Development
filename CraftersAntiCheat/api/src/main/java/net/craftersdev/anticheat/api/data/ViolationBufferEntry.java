package net.craftersdev.anticheat.api.data;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.Severity;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Immutable snapshot of a single violation entry stored in a player's buffer.
 *
 * @param checkName the name of the check that produced the flag
 * @param category  the category of the check
 * @param severity  the severity derived from the violation level
 * @param level     the raw violation level (&gt;= 0)
 * @param timestamp epoch millis when the flag occurred
 * @param details   optional free-form metadata (reach distance, speed, angle difference, etc.)
 */
public record ViolationBufferEntry(
        @NotNull String checkName,
        @NotNull CheckCategory category,
        @NotNull Severity severity,
        double level,
        long timestamp,
        @Nullable Map<String, Object> details
) {
}
