package dev.xunknown.craftersban.events;

import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import java.util.UUID;

/**
 * Fired when a player connects and CraftersBan detects that their IP address
 * matches a known IP of a <strong>currently banned</strong> player.
 *
 * <p>This event is <strong>cancelable</strong>. If cancelled, the connecting
 * player is <em>allowed to join</em> despite the alt detection (useful for
 * whitelisted households sharing an IP). If not cancelled, CraftersBan will
 * deny the login with the alt-detection kick message.
 *
 * <p><strong>Thread:</strong> Always fired on the <em>main server thread</em>
 * (inside the {@code PlayerLoginEvent} handler).
 *
 * <h3>Example — Whitelist shared IPs</h3>
 * <pre>{@code
 * @EventHandler
 * public void onAltDetect(AltDetectEvent event) {
 *     if (sharedIpWhitelist.contains(event.getPlayer().getAddress().getAddress())) {
 *         event.setCancelled(true); // Allow the connection
 *     }
 * }
 * }</pre>
 */
public final class AltDetectEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    /**
     * Indicates how confident CraftersBan is that the connecting player is
     * an alt of the banned account.
     */
    public enum RiskLevel {
        /** Only the IP address matches — low confidence (shared networks, VPNs). */
        LOW,
        /** IP + player name patterns match — moderate confidence. */
        MEDIUM,
        /**
         * IP + UUID history in DB match — high confidence (player has connected
         * with both accounts from the same machine).
         */
        HIGH
    }

    private final Player     joiningPlayer;
    private final UUID       linkedBannedUuid;
    private final String     linkedBannedName;
    private final Punishment activeBan;
    private final RiskLevel  riskLevel;
    private boolean          cancelled = false;

    /**
     * @param joiningPlayer   the player currently trying to connect
     * @param linkedBannedUuid UUID of the banned account this player is linked to
     * @param linkedBannedName display name of the banned account
     * @param activeBan        the active ban record of the linked account
     * @param riskLevel        how confident the detection is
     */
    public AltDetectEvent(
        Player joiningPlayer,
        UUID linkedBannedUuid,
        String linkedBannedName,
        Punishment activeBan,
        RiskLevel riskLevel
    ) {
        this.joiningPlayer    = joiningPlayer;
        this.linkedBannedUuid = linkedBannedUuid;
        this.linkedBannedName = linkedBannedName;
        this.activeBan        = activeBan;
        this.riskLevel        = riskLevel;
    }

    // ── Event data ────────────────────────────────────────────────────────────

    /**
     * Returns the {@link Player} who is attempting to join and was flagged as
     * a potential alt.
     *
     * @return the joining player (never {@code null})
     */
    public Player getPlayer() {
        return joiningPlayer;
    }

    /**
     * Returns the UUID of the <strong>banned</strong> account this player is
     * suspected of being an alt of.
     *
     * @return UUID of the banned main account
     */
    public UUID getLinkedBannedUuid() {
        return linkedBannedUuid;
    }

    /**
     * Returns the last known name of the banned account.
     *
     * @return name of the banned account
     */
    public String getLinkedBannedName() {
        return linkedBannedName;
    }

    /**
     * Returns the active ban record of the linked account.
     * Use this to read the ban reason, staff member, duration, etc.
     *
     * @return the active ban punishment (never {@code null})
     */
    public Punishment getActiveBan() {
        return activeBan;
    }

    /**
     * Returns how confident CraftersBan is about this alt detection.
     * Handlers may choose to block only {@code HIGH} confidence detections
     * and let {@code LOW} ones through.
     *
     * @return risk level (never {@code null})
     */
    public RiskLevel getRiskLevel() {
        return riskLevel;
    }

    // ── Cancellable ───────────────────────────────────────────────────────────

    /**
     * If {@code true}, the connecting player will be <strong>blocked</strong>
     * from joining (default behavior). If cancelled ({@code false}), the player
     * is allowed to connect despite the detected alt link.
     */
    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    /**
     * Set to {@code true} to <strong>allow</strong> the player to join despite
     * the alt detection (i.e. "cancel" the block, not the event itself).
     *
     * <p>Note: the semantics here follow the Bukkit convention where
     * {@code setCancelled(true)} prevents the <em>default action</em>, which in
     * this case is blocking the login.
     */
    @Override
    public void setCancelled(boolean allow) {
        this.cancelled = allow;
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
