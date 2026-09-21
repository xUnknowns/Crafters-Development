package net.craftersdev.anticheat.api.event;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Dispatched synchronously on the main server thread whenever a player
 * is flagged by any anti-cheat check.
 * <p>
 * Cancelling this event suppresses the flag entirely: violation counters
 * will not be incremented, the trust score will not be altered, and
 * no punishment pipeline will be triggered.
 */
public class PlayerFlagEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final IPlayerData data;
    private final String check;
    private final CheckCategory category;
    private final Severity severity;
    private final double violationLevel;
    private final Map<String, Object> details;

    private boolean cancelled;

    public PlayerFlagEvent(@NotNull Player player,
                           @NotNull IPlayerData data,
                           @NotNull String check,
                           @NotNull CheckCategory category,
                           @NotNull Severity severity,
                           double violationLevel,
                           @Nullable Map<String, Object> details) {
        this.player = player;
        this.data = data;
        this.check = check;
        this.category = category;
        this.severity = severity;
        this.violationLevel = violationLevel;
        this.details = details;
        this.cancelled = false;
    }

    @NotNull
    public Player getPlayer() {
        return player;
    }

    @NotNull
    public IPlayerData getData() {
        return data;
    }

    @NotNull
    public String getCheck() {
        return check;
    }

    @NotNull
    public CheckCategory getCategory() {
        return category;
    }

    @NotNull
    public Severity getSeverity() {
        return severity;
    }

    public double getViolationLevel() {
        return violationLevel;
    }

    @Nullable
    public Map<String, Object> getDetails() {
        return details;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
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
