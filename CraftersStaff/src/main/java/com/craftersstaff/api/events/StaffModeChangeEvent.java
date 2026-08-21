package com.craftersstaff.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player's staff mode status is changed.
 */
public class StaffModeChangeEvent extends Event implements Cancellable {
    private static final HandlerList handlers = new HandlerList();
    private final Player player;
    private final boolean enteringStaffMode;
    private boolean cancelled = false;

    public StaffModeChangeEvent(Player player, boolean enteringStaffMode) {
        this.player = player;
        this.enteringStaffMode = enteringStaffMode;
    }

    public Player getPlayer() {
        return player;
    }

    public boolean isEnteringStaffMode() {
        return enteringStaffMode;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }
}
