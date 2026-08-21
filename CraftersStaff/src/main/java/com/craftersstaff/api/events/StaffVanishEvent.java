package com.craftersstaff.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player's vanish status is changed.
 */
public class StaffVanishEvent extends Event {
    private static final HandlerList handlers = new HandlerList();
    private final Player player;
    private final boolean vanished;

    public StaffVanishEvent(Player player, boolean vanished) {
        this.player = player;
        this.vanished = vanished;
    }

    public Player getPlayer() {
        return player;
    }

    public boolean isVanished() {
        return vanished;
    }

    @Override
    public HandlerList getHandlers() {
        return handlers;
    }

    public static HandlerList getHandlerList() {
        return handlers;
    }
}
