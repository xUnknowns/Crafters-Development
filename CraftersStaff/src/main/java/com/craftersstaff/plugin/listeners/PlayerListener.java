package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public class PlayerListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public PlayerListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        plugin.getDatabaseManager().logAction(
            event.getPlayer().getUniqueId().toString(),
            event.getPlayer().getName(),
            "JOIN",
            "Server connection"
        );

        UUID uuid = event.getPlayer().getUniqueId();

        if (plugin.getDatabaseManager().isMySQL()) {
            plugin.getDatabaseManager().loadPlayerData(uuid.toString(), plugin.getStaffManager()).thenRun(() -> {
                Player player = Bukkit.getPlayer(uuid);
                if (player != null && player.isOnline()) {
                    handlePostLoadJoin(player);
                }
            });
        } else {
            plugin.getStaffManager().loadPlayer(uuid);
            handlePostLoadJoin(event.getPlayer());
        }
    }

    private void handlePostLoadJoin(Player player) {
        if (plugin.getStaffNetworkMessageListener() != null) {
            plugin.getStaffNetworkMessageListener().requestStaffMode(player);
        }

        if (plugin.getStaffManager().isInStaffMode(player)) {
            if (plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.restore-on-rejoin")) {
                plugin.getStaffManager().restoreStaffMode(player, true);
            } else {
                plugin.getStaffManager().disableStaffMode(player);
            }
        }

        if (!plugin.getStaffManager().isInStaffMode(player) && plugin.getStaffManager().isVanished(player)) {
            plugin.getStaffManager().refreshVanish(player, true);
        }

        if (plugin.getStaffManager().isFrozen(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("freeze.still-frozen"));
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.getDatabaseManager().logAction(
            event.getPlayer().getUniqueId().toString(),
            event.getPlayer().getName(),
            "QUIT",
            "Server disconnection"
        );

        UUID uuid = event.getPlayer().getUniqueId();

        if (plugin.getDatabaseManager().isMySQL()) {
            plugin.getStaffManager().savePlayerAsync(uuid);
        } else {
            plugin.getStaffManager().savePlayer(uuid);
        }

        plugin.syncStaffState(event.getPlayer());

        if (plugin.getStaffManager().isVanished(event.getPlayer())) {
            for (org.bukkit.entity.Player online : plugin.getServer().getOnlinePlayers()) {
                online.hidePlayer(plugin, event.getPlayer());
            }
        }

        plugin.getStaffManager().cleanup(uuid);
    }
}
