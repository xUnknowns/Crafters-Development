package net.craftersdev.anticheat.api.event;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Dispatched whenever a player's trust score is recalculated (either
 * through a violation, a decay tick, or an explicit API call).
 * <p>
 * This event is <b>not cancellable</b>. To prevent score changes, cancel
 * the upstream {@link PlayerFlagEvent} instead.
 */
public class PlayerTrustScoreChangeEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final double oldScore;
    private final double newScore;

    public PlayerTrustScoreChangeEvent(@NotNull Player player, double oldScore, double newScore) {
        this.player = player;
        this.oldScore = oldScore;
        this.newScore = newScore;
    }

    @NotNull
    public Player getPlayer() {
        return player;
    }

    public double getOldScore() {
        return oldScore;
    }

    public double getNewScore() {
        return newScore;
    }

    @Override
    @NotNull
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    @NotNull
    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
