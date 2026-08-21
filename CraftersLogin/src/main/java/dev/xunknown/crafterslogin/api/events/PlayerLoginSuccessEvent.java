package dev.xunknown.crafterslogin.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/**
 * Fired when a player successfully logs in.
 * This can happen via the /login command or automatic premium authentication.
 */
public class PlayerLoginSuccessEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final boolean isPremiumAuth;

    public PlayerLoginSuccessEvent(Player player, boolean isPremiumAuth) {
        this.player = player;
        this.isPremiumAuth = isPremiumAuth;
    }

    public Player getPlayer() {
        return player;
    }

    /**
     * Checks if the login was handled by automatic premium authentication.
     * @return true if logged in via premium cache, false if via password.
     */
    public boolean isPremiumAuth() {
        return isPremiumAuth;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
