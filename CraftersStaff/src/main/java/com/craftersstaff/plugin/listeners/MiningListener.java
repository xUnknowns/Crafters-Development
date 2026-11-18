package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.EnumSet;
import java.util.Set;

/**
 * Ships watched block breaks to the core.
 *
 * <p>This listener used to own the whole rule: the per-player window, the threshold and the
 * "every fifth block" anti-spam, which never actually fired because the alert was sent before the
 * modulo check. Counting now lives in {@code alerts.rs}; the only work left here is the cheap
 * pre-filter that keeps a busy server from paying a bridge call for every block in the world.</p>
 *
 * <p>The bypass (permission or creative) is not checked here either: it travels as a flag, so the
 * core remains the single authority on who is counted.</p>
 */
public class MiningListener implements Listener {

    /** How often the cached rules are re-read, so {@code /craftersstaff reload} is picked up. */
    private static final long CACHE_MILLIS = 30_000L;

    private final CraftersStaffPlugin plugin;

    private Set<Material> watchedBlocks = EnumSet.noneOf(Material.class);
    private boolean enabled = true;
    private long loadedAt;

    public MiningListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        refresh();
    }

    private void refresh() {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        enabled = config.getBoolean("features.mining-alerts.enabled", true);

        Set<Material> parsed = EnumSet.noneOf(Material.class);
        for (String name : config.getStringList("features.mining-alerts.watched-blocks")) {
            try {
                parsed.add(Material.valueOf(name.trim().toUpperCase()));
            } catch (IllegalArgumentException unknown) {
                // A material this server version does not have; nothing to watch.
            }
        }
        watchedBlocks = parsed;
        loadedAt = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (System.currentTimeMillis() - loadedAt > CACHE_MILLIS) {
            refresh();
        }
        if (!enabled) {
            return;
        }

        Material broken = event.getBlock().getType();
        if (!watchedBlocks.contains(broken)) {
            return;
        }

        plugin.getStaffManager().sampleMining(event.getPlayer(), broken.name());
    }
}
