package com.craftersstaff.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player is frozen.
 */
public class PlayerFreezeEvent extends Event {
    private static final HandlerList handlers = new HandlerList();
    private final Player target;
    private final Player staff;

    public PlayerFreezeEvent(Player target, Player staff) {
        this.target = target;
        this.staff = staff;
    }

    public Player getTarget() {
        return target;
    }

    public Player getStaff() {
        return staff;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }
}
