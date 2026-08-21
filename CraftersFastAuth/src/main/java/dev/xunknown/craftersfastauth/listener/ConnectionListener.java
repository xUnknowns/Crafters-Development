package dev.xunknown.craftersfastauth.listener;

/*
 * Adapted from FastLogin ConnectionListener (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 */

import dev.xunknown.craftersfastauth.CraftersFastAuth;
import dev.xunknown.craftersfastauth.session.PremiumSession;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerLoginEvent.Result;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Handles player join/quit events:
 * - On join: if the player has a verified premium session, auto-login via CraftersLogin.
 * - On quit: clean up the session.
 */
public class ConnectionListener implements Listener {

    // Small delay to let auth plugins initialize the player (10 ticks = 0.5s)
    private static final long FORCE_LOGIN_DELAY = 10L;

    private final CraftersFastAuth plugin;

    public ConnectionListener(CraftersFastAuth plugin) {
        this.plugin = plugin;
    }

    /** Block connections before server is ready (ProtocolLib needs to be injected first). */
    @EventHandler(priority = EventPriority.LOWEST)
    @SuppressWarnings("deprecation")
    public void onPlayerLogin(PlayerLoginEvent event) {
        if (event.getResult() == Result.ALLOWED && !plugin.isServerReady()) {
            event.disallow(Result.KICK_OTHER, "§cServer is not fully started yet. Please retry.");
        }
    }

    /** After the player joins the world, check if we should auto-login them. */
    @EventHandler(ignoreCancelled = true)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        Bukkit.getScheduler().runTaskLaterAsynchronously(plugin, () -> {
            PremiumSession session = plugin.getSession(player.spigot().getRawAddress());
            if (session == null) {
                plugin.getLogger().info("[Connection] No premium session for " + player.getName()
                        + " — normal login expected");
                return;
            }

            if (session.isVerifiedPremium()) {
                plugin.getLogger().info("[Connection] Premium verified — force-logging in " + player.getName());
                // Bridge call must be on main thread for some auth plugins
                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.getBridge().forceLogin(player);
                });
            }

            // Clean up the session after use
            plugin.removeSession(player.spigot().getRawAddress());

        }, FORCE_LOGIN_DELAY);
    }

    /** Clean up session data when the player disconnects. */
    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        plugin.removeSession(event.getPlayer().spigot().getRawAddress());
    }
}
