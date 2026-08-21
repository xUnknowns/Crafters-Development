package dev.xunknown.craftersban.api;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * An immutable, point-in-time snapshot of a player's punishment record.
 *
 * <p>Obtained via {@link CraftersBanAPI#getProfile(UUID)}.
 * Because this is a <em>snapshot</em>, it will not reflect punishments applied
 * after the {@code CompletableFuture} completed. Call {@code getProfile} again
 * to get fresh data.
 *
 * <pre>{@code
 * api.getProfile(uuid).thenAccept(profile -> {
 *     if (profile.isCurrentlyBanned()) {
 *         profile.getActiveBan().ifPresent(ban ->
 *             Bukkit.getLogger().info(profile.getName() + " is banned: " + ban.getReason()));
 *     }
 * });
 * }</pre>
 */
public final class PunishmentProfile {

    private final UUID             uuid;
    private final String           name;
    private final Punishment       activeBan;   // null if not banned
    private final Punishment       activeMute;  // null if not muted
    private final List<Punishment> activeWarnings;
    private final List<Punishment> history;
    private final int              totalPunishments;

    /**
     * Constructs an immutable profile. All list parameters are wrapped in
     * unmodifiable views — originals are not retained.
     */
    public PunishmentProfile(
        UUID uuid,
        String name,
        Punishment activeBan,
        Punishment activeMute,
        List<Punishment> activeWarnings,
        List<Punishment> history
    ) {
        this.uuid             = uuid;
        this.name             = name != null ? name : "Unknown";
        this.activeBan        = activeBan;
        this.activeMute       = activeMute;
        this.activeWarnings   = Collections.unmodifiableList(activeWarnings  != null ? activeWarnings  : Collections.emptyList());
        this.history          = Collections.unmodifiableList(history          != null ? history          : Collections.emptyList());
        this.totalPunishments = this.history.size();
    }

    // ── Identity ──────────────────────────────────────────────────────────────

    /** The player's UUID. Never {@code null}. */
    public UUID getUniqueId() { return uuid; }

    /** The player's last known name. Never {@code null} — defaults to {@code "Unknown"}. */
    public String getName()   { return name; }

    // ── Active status ─────────────────────────────────────────────────────────

    /**
     * Returns {@code true} if the player has a currently active ban (including IP ban).
     *
     * @return active ban status
     */
    public boolean isCurrentlyBanned() {
        return activeBan != null && activeBan.isActive();
    }

    /**
     * Returns {@code true} if the player has a currently active mute (including IP mute).
     *
     * @return active mute status
     */
    public boolean isCurrentlyMuted() {
        return activeMute != null && activeMute.isActive();
    }

    /**
     * Returns {@code true} if the player has at least one active warning.
     *
     * @return active warning status
     */
    public boolean hasActiveWarnings() {
        return !activeWarnings.isEmpty();
    }

    /**
     * Returns whether the player has any <strong>active</strong> punishment
     * of the specified type.
     *
     * @param type punishment type to check
     * @return {@code true} if an active punishment of that type exists
     */
    public boolean isActive(PunishmentType type) {
        switch (type) {
            case BAN:
            case IP_BAN:
                return isCurrentlyBanned();
            case MUTE:
            case IP_MUTE:
                return isCurrentlyMuted();
            case WARN:
                return hasActiveWarnings();
            default:
                return false;
        }
    }

    // ── Active punishment access ──────────────────────────────────────────────

    /**
     * Returns the player's active ban record, or {@link Optional#empty()} if
     * they are not currently banned.
     *
     * @return optional active ban
     */
    public Optional<Punishment> getActiveBan() {
        return Optional.ofNullable(activeBan);
    }

    /**
     * Returns the player's active mute record, or {@link Optional#empty()} if
     * they are not currently muted.
     *
     * @return optional active mute
     */
    public Optional<Punishment> getActiveMute() {
        return Optional.ofNullable(activeMute);
    }

    /**
     * Returns an unmodifiable list of all currently active warnings for
     * this player, ordered newest first.
     *
     * @return active warnings (never {@code null}, may be empty)
     */
    public List<Punishment> getActiveWarnings() {
        return activeWarnings;
    }

    // ── Full history ──────────────────────────────────────────────────────────

    /**
     * Returns the player's full punishment history (active, expired, and removed),
     * ordered newest first, as an <em>unmodifiable</em> list.
     *
     * @return punishment history (never {@code null}, may be empty)
     */
    public List<Punishment> getHistory() {
        return history;
    }

    /**
     * The total number of punishment records (active + expired + removed)
     * found in this snapshot.
     *
     * @return total punishment count
     */
    public int getTotalPunishments() {
        return totalPunishments;
    }

    // ── Active punishments convenience list ───────────────────────────────────

    /**
     * Returns a list containing all <em>currently active</em> punishments
     * (ban + mute + warnings), derived from this snapshot.
     *
     * @return unmodifiable list of active punishments
     */
    public List<Punishment> getActivePunishments() {
        java.util.List<Punishment> active = new java.util.ArrayList<>();
        if (isCurrentlyBanned()) active.add(activeBan);
        if (isCurrentlyMuted())  active.add(activeMute);
        active.addAll(activeWarnings);
        return Collections.unmodifiableList(active);
    }

    @Override
    public String toString() {
        return "PunishmentProfile{uuid=" + uuid
            + ", name=" + name
            + ", banned=" + isCurrentlyBanned()
            + ", muted=" + isCurrentlyMuted()
            + ", warnings=" + activeWarnings.size()
            + ", total=" + totalPunishments
            + '}';
    }
}
