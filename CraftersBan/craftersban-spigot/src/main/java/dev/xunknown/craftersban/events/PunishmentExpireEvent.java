package dev.xunknown.craftersban.events;

import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a <strong>timed punishment expires naturally</strong> or is
 * cleaned up by the CraftersBan expiry scheduler.
 *
 * <p>This event is <strong>not cancelable</strong>. By the time it fires,
 * the punishment has already been deactivated in the database.
 *
 * <p>Use cases:
 * <ul>
 *   <li>Notifying a player via a message system that their ban has expired.</li>
 *   <li>Logging expiration events to an external audit system.</li>
 *   <li>Sending a Discord notification for expired bans.</li>
 * </ul>
 *
 * <p><strong>Thread:</strong> Always fired on the <em>async</em> thread that
 * runs the expiry check task. Synchronize to the main thread if you need to
 * send packets or interact with Bukkit entities.
 *
 * <h3>Example</h3>
 * <pre>{@code
 * @EventHandler
 * public void onExpire(PunishmentExpireEvent event) {
 *     if (event.getExpireReason() == PunishmentExpireEvent.ExpireReason.NATURAL) {
 *         Bukkit.getLogger().info(event.getPunishment().getName() + "'s ban has expired.");
 *     }
 * }
 * }</pre>
 */
public final class PunishmentExpireEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    /**
     * Describes why a punishment was deactivated.
     */
    public enum ExpireReason {
        /** The punishment reached its end time naturally. */
        NATURAL,

        /** The punishment was manually revoked by a staff member. */
        REVOKED,

        /** The punishment was removed by the system (e.g. database reset or import). */
        SYSTEM
    }

    private final Punishment  punishment;
    private final ExpireReason reason;

    /**
     * @param punishment the punishment that just expired
     * @param reason     why the punishment ended
     */
    public PunishmentExpireEvent(Punishment punishment, ExpireReason reason) {
        super(true); // async
        this.punishment = punishment;
        this.reason     = reason;
    }

    // ── Event data ────────────────────────────────────────────────────────────

    /**
     * Returns the punishment that has expired.
     *
     * @return the expired punishment record (never {@code null})
     */
    public Punishment getPunishment() {
        return punishment;
    }

    /**
     * Returns the reason why this punishment was deactivated.
     *
     * @return expire reason (never {@code null})
     */
    public ExpireReason getExpireReason() {
        return reason;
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
