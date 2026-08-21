package dev.xunknown.craftersban.events;

import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired <strong>after</strong> a punishment has been successfully persisted
 * to the database and the cache has been updated.
 *
 * <p>This event is <strong>not cancelable</strong>. Use {@link PlayerPrePunishEvent}
 * if you need to prevent a punishment from being applied.
 *
 * <p>Ideal use cases for this event:
 * <ul>
 *   <li>Sending Discord webhook notifications.</li>
 *   <li>Recording punishment analytics to an external system.</li>
 *   <li>Triggering custom rewards or rank changes on unban.</li>
 *   <li>Syncing punishment data to a web panel.</li>
 * </ul>
 *
 * <p><strong>Thread:</strong> May be fired on an <em>async thread</em>
 * (after the DB write completes). Synchronize back to the main thread before
 * performing Bukkit API calls.
 *
 * <h3>Example — External analytics</h3>
 * <pre>{@code
 * @EventHandler
 * public void onPunish(PlayerPunishEvent event) {
 *     Punishment p = event.getPunishment();
 *     analytics.record(p.getType(), p.getUuid(), p.getReason(), p.getStart());
 * }
 * }</pre>
 */
public final class PlayerPunishEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Punishment    punishment;
    private final CommandSender executor;
    private final boolean       wasRevoked;

    /**
     * @param punishment the punishment that was just applied or revoked
     * @param executor   the command sender who triggered the action
     * @param wasRevoked {@code true} if this event represents a revocation
     *                   (unban/unmute/unwarn) rather than an application
     */
    public PlayerPunishEvent(Punishment punishment, CommandSender executor, boolean wasRevoked) {
        super(true); // async = true — this event may fire off the main thread
        this.punishment = punishment;
        this.executor   = executor;
        this.wasRevoked = wasRevoked;
    }

    // ── Event data ────────────────────────────────────────────────────────────

    /**
     * Returns the punishment that was applied or revoked.
     * The {@link Punishment#getId()} field is guaranteed to be populated
     * (the DB insert has already completed).
     *
     * @return the punishment record (never {@code null})
     */
    public Punishment getPunishment() {
        return punishment;
    }

    /**
     * Returns the {@link CommandSender} who triggered this punishment action.
     *
     * @return the executor (never {@code null})
     */
    public CommandSender getExecutor() {
        return executor;
    }

    /**
     * Returns {@code true} if this event represents a <em>revocation</em>
     * (i.e. unban, unmute, or unwarn). Returns {@code false} for new punishments.
     *
     * @return {@code true} if revoked, {@code false} if newly applied
     */
    public boolean wasRevoked() {
        return wasRevoked;
    }

    // ── Bukkit boilerplate ────────────────────────────────────────────────────

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
