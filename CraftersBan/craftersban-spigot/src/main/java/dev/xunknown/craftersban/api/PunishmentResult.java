package dev.xunknown.craftersban.api;

import dev.xunknown.craftersban.api.models.Punishment;
import java.util.Optional;

/**
 * Represents the immutable outcome of a {@link CraftersBanAPI#dispatchPunishment}
 * or {@link CraftersBanAPI#revokeActivePunishment} call.
 *
 * <p>Always check {@link #isSuccessful()} before reading {@link #getPunishment()}.
 *
 * <pre>{@code
 * api.dispatchPunishment(request).thenAccept(result -> {
 *     if (result.isSuccessful()) {
 *         result.getPunishment().ifPresent(p ->
 *             Bukkit.getLogger().info("Applied ban #" + p.getId()));
 *     } else {
 *         Bukkit.getLogger().warning("Failed: " + result.getFailureReason().orElse("?"));
 *     }
 * });
 * }</pre>
 */
public final class PunishmentResult {

    // ── Failure reason enumeration ────────────────────────────────────────────

    /**
     * Describes why a punishment dispatch failed.
     */
    public enum FailureReason {

        /** The player is already under an active punishment of the same type. */
        ALREADY_PUNISHED,

        /** The target player could not be found (offline and not in the database). */
        PLAYER_NOT_FOUND,

        /** A {@code PlayerPrePunishEvent} listener cancelled the action. */
        CANCELLED_BY_EVENT,

        /** The executor does not have the required permission. */
        PERMISSION_DENIED,

        /** The target player is in the protected-players list. */
        PLAYER_PROTECTED,

        /** The executor cannot issue permanent punishments. */
        PERMANENT_NOT_ALLOWED,

        /** An unexpected database error occurred. Check console for details. */
        DATABASE_ERROR,

        /** The specified punishment ID or record was not found. */
        NOT_FOUND,

        /** There is no active punishment of the requested type to revoke. */
        NOT_ACTIVE,

        /** An unclassified internal error occurred. */
        INTERNAL_ERROR
    }

    // ── State ─────────────────────────────────────────────────────────────────

    private final boolean        successful;
    private final Punishment     punishment;    // null on failure
    private final FailureReason  failureReason; // null on success
    private final String         failureMessage;

    // ── Private constructor — use factory methods ─────────────────────────────

    private PunishmentResult(boolean successful, Punishment punishment,
                              FailureReason failureReason, String failureMessage) {
        this.successful     = successful;
        this.punishment     = punishment;
        this.failureReason  = failureReason;
        this.failureMessage = failureMessage;
    }

    // ── Factory methods ───────────────────────────────────────────────────────

    /**
     * Creates a successful result wrapping the persisted punishment record.
     *
     * @param punishment the punishment that was applied or revoked
     * @return a successful {@code PunishmentResult}
     */
    public static PunishmentResult success(Punishment punishment) {
        return new PunishmentResult(true, punishment, null, null);
    }

    /**
     * Creates a failure result with a structured reason and human-readable message.
     *
     * @param reason  the structured failure reason
     * @param message a human-readable description for logging
     * @return a failed {@code PunishmentResult}
     */
    public static PunishmentResult failure(FailureReason reason, String message) {
        return new PunishmentResult(false, null, reason, message);
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    /**
     * Returns {@code true} if the punishment was successfully applied or revoked.
     *
     * @return {@code true} on success
     */
    public boolean isSuccessful() {
        return successful;
    }

    /**
     * Returns the resulting {@link Punishment} record on success.
     * On failure, returns {@link Optional#empty()}.
     *
     * @return optional punishment
     */
    public Optional<Punishment> getPunishment() {
        return Optional.ofNullable(punishment);
    }

    /**
     * Returns the structured {@link FailureReason} on failure.
     * On success, returns {@link Optional#empty()}.
     *
     * @return optional failure reason enum
     */
    public Optional<FailureReason> getFailureReasonType() {
        return Optional.ofNullable(failureReason);
    }

    /**
     * Returns the human-readable failure message on failure.
     * On success, returns {@link Optional#empty()}.
     *
     * @return optional failure message string
     */
    public Optional<String> getFailureReason() {
        return Optional.ofNullable(failureMessage);
    }

    @Override
    public String toString() {
        if (successful) {
            return "PunishmentResult{SUCCESS, id=" + (punishment != null ? punishment.getId() : "?") + "}";
        }
        return "PunishmentResult{FAILURE, reason=" + failureReason + ", msg=" + failureMessage + "}";
    }
}
