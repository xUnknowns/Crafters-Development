package com.craftersstaff.plugin.listeners;

import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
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
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        log(uuid, player.getName(), "JOIN", "Server connection");

        // The store answers asynchronously whether it is MySQL or the local file, so there is a
        // single path now: load, then finish the join on the main thread.
        plugin.getStaffManager().loadPlayer(uuid);
        handlePostLoadJoin(player);
    }

    /** Fire-and-forget audit line. A lost log line never blocks a login or a logout. */
    private void log(UUID uuid, String name, String action, String details) {
        RecordsClient client = plugin.getRecords();
        if (client == null) {
            return;
        }
        client.logAction(uuid, name, action, details).exceptionally(failure -> null);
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
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        log(uuid, player.getName(), "QUIT", "Server disconnection");

        // Persist first: the state the database has to remember is the one the player left with.
        plugin.getStaffManager().savePlayerAsync(uuid);

        plugin.syncStaffState(player);

        if (plugin.getLocalState().isVanished(uuid)) {
            for (org.bukkit.entity.Player online : plugin.getServer().getOnlinePlayers()) {
                online.hidePlayer(plugin, player);
            }
        }

        if (plugin.getLocalState().isFrozen(uuid)) {
            log(uuid, player.getName(), "FREEZE_LOGOUT", "Player logged out while frozen");
        }

        StaffGate gate = plugin.getStaffGate();
        if (gate != null) {
            // The session ends here, but the snapshot file stays: it is what the next join uses to
            // recover the real inventory, so releasing it would lose the player's items.
            gate.dispatch(StaffEnvelopes.modeQuit(uuid, player.getName()));

            // Releases vanish, freeze and chat bindings, notifies the staff member watching this
            // player and runs the ban command when the server asked for it.
            gate.dispatch(StaffEnvelopes.named(
                    GateWire.StaffEvent.PLAYER_QUIT, uuid, 0, player.getName()));
        }

        plugin.getStaffManager().cleanup(uuid);
    }
}
