package dev.xunknown.craftersban.listeners;

import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Active punishment caching and TTL expiry are managed inside CraftersGate's Rust core.
 */
public class PlayerQuitListener implements Listener {

    @Inject
    public PlayerQuitListener(CraftersBan plugin) {
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        // Cache invalidation is handled natively in Rust upon state/punishment changes and TTL expiry.
    }
}
