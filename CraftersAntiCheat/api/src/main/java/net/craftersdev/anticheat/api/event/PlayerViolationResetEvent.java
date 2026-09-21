package net.craftersdev.anticheat.api.event;

import net.craftersdev.anticheat.api.data.IPlayerData;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

/**
 * Dispatched after a player's violation history has been fully cleared
 * via {@link IPlayerData#resetViolations()}.
 * <p>
 * At the time this event is fired, the trust score has already been restored
 * to its default value and all counters have been zeroed.
 */
public class PlayerViolationResetEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final IPlayerData data;

    public PlayerViolationResetEvent(@NotNull Player player, @NotNull IPlayerData data) {
        this.player = player;
        this.data = data;
    }

    @NotNull
    public Player getPlayer() {
        return player;
    }

    @NotNull
    public IPlayerData getData() {
        return data;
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
