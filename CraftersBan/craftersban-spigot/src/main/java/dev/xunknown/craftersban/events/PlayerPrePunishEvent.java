package dev.xunknown.craftersban.events;

import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.command.CommandSender;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired <strong>before</strong> a punishment is written to the database.
 *
 * <p>This event is <strong>cancelable</strong>. If cancelled, the punishment
 * will not be applied and the executor will receive the cancel reason message.
 *
 * <p>Listeners may also modify the {@link Punishment} object directly (e.g. to
 * change the reason or duration) before it is persisted.
 *
 * <p><strong>Thread:</strong> Always fired on the <em>main server thread</em>.
 *
 * <h3>Example — Custom protection plugin</h3>
 * <pre>{@code
 * @EventHandler
 * public void onPrePunish(PlayerPrePunishEvent event) {
 *     if (isVIPPlayer(event.getPunishment().getUuid())) {
 *         event.setCancelled(true);
 *         event.setCancelReason("VIP players cannot be punished.");
 *     }
 * }
 * }</pre>
 */
public final class PlayerPrePunishEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Punishment    punishment;
    private final CommandSender executor;
    private boolean             cancelled     = false;
    private String              cancelReason  = "Punishment cancelled by a plugin.";

    /**
     * @param punishment the punishment about to be applied (mutable — modifications
     *                   are persisted if the event is not cancelled)
     * @param executor   the staff member or CONSOLE that issued the command
     */
    public PlayerPrePunishEvent(Punishment punishment, CommandSender executor) {
        this.punishment = punishment;
        this.executor   = executor;
    }

    // ── Event data ────────────────────────────────────────────────────────────

    /**
     * Returns the punishment that is about to be applied.
     *
     * <p>Listeners <em>may</em> modify mutable fields (e.g. {@code setReason()},
     * {@code setDuration()}) to adjust the punishment. If the event is cancelled,
     * changes have no effect.
     *
     * @return the pending punishment (never {@code null})
     */
    public Punishment getPunishment() {
        return punishment;
    }

    /**
     * Returns the {@link CommandSender} who issued the punishment command.
     * May be a {@link org.bukkit.entity.Player} or {@link org.bukkit.command.ConsoleCommandSender}.
     *
     * @return the executor (never {@code null})
     */
    public CommandSender getExecutor() {
        return executor;
    }

    // ── Cancellable ───────────────────────────────────────────────────────────

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    /**
     * Returns the reason message that will be sent to the executor when the
     * event is cancelled. Defaults to {@code "Punishment cancelled by a plugin."}.
     *
     * @return cancel reason message (never {@code null})
     */
    public String getCancelReason() {
        return cancelReason;
    }

    /**
     * Sets the message sent to the executor when this event is cancelled.
     * Supports legacy color codes ({@code &}) and MiniMessage tags.
     *
     * @param reason the message to display (must not be {@code null})
     */
    public void setCancelReason(String reason) {
        this.cancelReason = reason != null ? reason : "";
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
