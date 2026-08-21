package com.craftersstaff.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

public class VanishStateChangeEvent extends Event implements Cancellable {
    private static final HandlerList handlers = new HandlerList();
    private final Player player;
    private final boolean isVanishing;
    private boolean cancelled = false;

    public VanishStateChangeEvent(Player player, boolean isVanishing) {
        this.player = player;
        this.isVanishing = isVanishing;
    }

    public Player getPlayer() {
        return player;
    }

    public boolean isVanishing() {
        return isVanishing;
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
