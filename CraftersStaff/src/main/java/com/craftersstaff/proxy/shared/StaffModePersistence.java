package com.craftersstaff.proxy.shared;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.utils.EnvironmentDetector;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.utils.MessageUtils;

import org.bukkit.entity.Player;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.DataInputStream;

import java.io.IOException;
import java.util.UUID;


/**
 * Manages staff mode persistence across server switches and disconnections.
 * When a player disconnects, their staff state is saved to the proxy's database.
 * When they rejoin, the state is restored.
 */
public class StaffModePersistence {

    private final CraftersStaffPlugin plugin;
    private static final String CHANNEL = "craftersstaff:main";

    // Message subchannels for persistence
    public static final String PERSISTENCE_SAVE = "PERSISTENCE_SAVE";
    public static final String PERSISTENCE_RESTORE = "PERSISTENCE_RESTORE";
    public static final String PERSISTENCE_RESPONSE = "PERSISTENCE_RESPONSE";

    public StaffModePersistence(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    /**
     * Save staff state when player disconnects or switches servers.
     * In proxy mode: sends state to proxy for storage
     * In standalone mode: saves to local database
     */
    public void saveStaffState(Player player, boolean staffMode, boolean vanish, boolean freeze) {
        UUID playerId = player.getUniqueId();

        StaffState state = new StaffState(playerId, player.getName());
        state.setStaffMode(staffMode);
        state.setVanished(vanish);
        state.setFrozen(freeze);

        if (EnvironmentDetector.isProxyDetected()) {
            // Send to proxy for storage
            sendStateToProxy(playerId, state);
        } else {
            // Save to local database
            saveToLocalDatabase(playerId, state);
        }

        // Notify player
        if (player.isOnline()) {
            player.sendMessage(MessageUtils.getMessage("persistence.staff-state-saved", player));
        }
    }

    /**
     * Restore staff state when player joins.
     * In proxy mode: requests state from proxy
     * In standalone mode: loads from local database
     */
    public void restoreStaffState(Player player) {
        UUID playerId = player.getUniqueId();

        if (EnvironmentDetector.isProxyDetected()) {
            // Request from proxy
            requestStateFromProxy(playerId);
        } else {
            // Load from local database
            StaffState state = loadFromLocalDatabase(playerId);
            if (state != null) {
                applyStaffState(player, state);
            }
        }
    }

    /**
     * Handle persistence response from proxy
     */
    public void handlePersistenceResponse(DataInputStream in) throws IOException {
        String playerIdStr = in.readUTF();
        UUID playerId = UUID.fromString(playerIdStr);
        boolean hasState = in.readBoolean();

        if (!hasState) {
            return;
        }

        boolean staffMode = in.readBoolean();
        boolean vanish = in.readBoolean();
        boolean freeze = in.readBoolean();

        Player player = plugin.getServer().getPlayer(playerId);
        if (player != null && player.isOnline()) {
            StaffState state = new StaffState(playerId, player.getName());
            state.setStaffMode(staffMode);
            state.setVanished(vanish);
            state.setFrozen(freeze);
            applyStaffState(player, state);
        }
    }

    /**
     * Send staff state to proxy for storage
     */
    private void sendStateToProxy(UUID playerId, StaffState state) {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {

            out.writeUTF(PERSISTENCE_SAVE);
            out.writeUTF(playerId.toString());
            out.writeUTF(state.getPlayerName());
            out.writeBoolean(state.isStaffMode());
            out.writeBoolean(state.isVanished());
            out.writeBoolean(state.isFrozen());
            out.writeUTF(plugin.getConfig().getString("settings.server-name", plugin.getServer().getName()));

            // Send via plugin messaging
            if (!plugin.getServer().getOnlinePlayers().isEmpty()) {
                var player = plugin.getServer().getOnlinePlayers().iterator().next();
                player.sendPluginMessage(plugin, CHANNEL, byteOut.toByteArray());
            }

            if (plugin.getConfig().getBoolean("settings.debug", false)) {
                ConsoleUtil.debug(plugin, "[Persistence] Sent staff state to proxy for " + state.getPlayerName());
            }

        } catch (IOException e) {
            ConsoleUtil.error(plugin, "[Persistence] Failed to send state to proxy: " + e.getMessage());
        }
    }

    /**
     * Request staff state from proxy
     */
    private void requestStateFromProxy(UUID playerId) {
        try (ByteArrayOutputStream byteOut = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(byteOut)) {

            out.writeUTF(PERSISTENCE_RESTORE);
            out.writeUTF(playerId.toString());
            out.writeUTF(plugin.getConfig().getString("settings.server-name", plugin.getServer().getName()));

            // Send via plugin messaging
            if (!plugin.getServer().getOnlinePlayers().isEmpty()) {
                var player = plugin.getServer().getOnlinePlayers().iterator().next();
                player.sendPluginMessage(plugin, CHANNEL, byteOut.toByteArray());
            }

            if (plugin.getConfig().getBoolean("settings.debug", false)) {
                ConsoleUtil.debug(plugin, "[Persistence] Requested staff state from proxy for " + playerId);
            }

        } catch (IOException e) {
            ConsoleUtil.error(plugin, "[Persistence] Failed to request state from proxy: " + e.getMessage());
        }
    }

    /**
     * Save staff state to local database
     */
    private void saveToLocalDatabase(UUID playerId, StaffState state) {
        RecordsClient client = plugin.getRecords();
        if (client == null || !client.isReady()) {
            return;
        }
        String server = plugin.getConfig().getString("settings.server-name",
                plugin.getServer().getName());
        client.saveState(playerId, state.isStaffMode(), state.isVanished(), state.isFrozen(), server)
                .exceptionally(failure -> {
                    ConsoleUtil.warn(plugin, "[Persistence] Could not save staff state for "
                            + state.getPlayerName() + ": " + failure.getMessage());
                    return null;
                });

        if (plugin.getConfig().getBoolean("settings.debug", false)) {
            ConsoleUtil.debug(plugin, "[Persistence] Saved staff state to the records store for " + state.getPlayerName());
        }
    }

    /**
     * Load staff state from the records store.
     *
     * <p>The read is asynchronous, and the join path already asks for it through
     * {@code StaffManager.loadPlayer}. Returning {@code null} here keeps a single loader instead
     * of two racing ones.</p>
     */
    private StaffState loadFromLocalDatabase(UUID playerId) {
        return null;
    }

    /**
     * Apply staff state to player
     */
    private void applyStaffState(Player player, StaffState state) {
        if (!player.hasPermission("craftersstaff.use")) {
            return;
        }

        // Apply staff mode
        if (state.isStaffMode() && plugin.getStaffManager() != null) {
            plugin.getStaffManager().enableStaffMode(player);
            player.sendMessage(MessageUtils.getMessage("persistence.staff-mode-restored", player));
        }

        // Apply vanish
        if (state.isVanished() && plugin.getStaffManager() != null) {
            plugin.getStaffManager().setVanished(player, state.isVanished(), true);
            player.sendMessage(MessageUtils.getMessage("persistence.vanish-restored", player));
        }

        if (plugin.getConfig().getBoolean("settings.debug", false)) {
            ConsoleUtil.debug(plugin, "[Persistence] Restored staff state for " + player.getName());
        }
    }

    /**
     * Handle player disconnect - save their state
     */
    public void handlePlayerDisconnect(Player player) {
        if (plugin.getStaffManager() == null) {
            return;
        }

        boolean inStaffMode = plugin.getStaffManager().isInStaffMode(player);
        boolean isVanished = plugin.getStaffManager().isVanished(player);
        boolean isFrozen = plugin.getStaffManager().isFrozen(player);

        // Only save if player had any staff state active
        if (inStaffMode || isVanished || isFrozen) {
            saveStaffState(player, inStaffMode, isVanished, isFrozen);
        }
    }

    /**
     * Handle player join - restore their state
     */
    public void handlePlayerJoin(Player player) {
        if (!player.hasPermission("craftersstaff.use")) {
            return;
        }

        // Small delay to ensure player is fully loaded
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
            restoreStaffState(player);
        }, 20L); // 1 second delay
    }
}
