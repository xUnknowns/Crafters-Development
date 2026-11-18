package com.craftersgate.plugin.bus;

import com.craftersgate.plugin.GateConsole;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Executes CraftersStaff commands that arrive from the proxy.
 *
 * <p>When CraftersStaff is installed on the proxy only, the backend has no command catalogue at
 * all. Gate already lives on every backend, so it borrows the last hop: the proxy resolves the
 * arguments against the whole network (that is why tab completion is global) and sends one
 * {@code COMMAND_REQUEST}; this bridge replays the line on the server that owns the world.</p>
 *
 * <p>A command is run as the staff member when it is local, and on the console when the staff
 * member stayed on another backend and the command targets a player here. Unknown command names
 * are dropped: the channel is an internal bridge, not a remote console.</p>
 */
public final class StaffCommandBridge implements PluginMessageListener {

    /** Channel owned by the satellite; Gate only registers it when the satellite is absent. */
    public static final String CHANNEL = "craftersstaff:main";

    public static final String COMMAND_REQUEST = "COMMAND_REQUEST";

    /** Canonical names and aliases declared by CraftersStaff in {@code commands.yml}. */
    private static final Set<String> ALLOWED = Set.of(
            "staff", "s", "mod",
            "freeze", "unfreeze",
            "vanish", "v",
            "clearchat", "clear", "cc",
            "inspect", "invsee",
            "note",
            "craftersstaff", "cs",
            "report",
            "stafflist", "slist",
            "staffchat", "sc",
            "freezerchat");

    private static final int REPORT_EVERY = 50;

    private final Plugin plugin;
    private final Logger logger;
    private int rejected;

    private StaffCommandBridge(Plugin plugin, Logger logger) {
        this.plugin = plugin;
        this.logger = logger;
    }

    /** Registers the bridge. Only meaningful on a backend without a local CraftersStaff. */
    public static void install(Plugin plugin) {
        StaffCommandBridge bridge = new StaffCommandBridge(plugin, plugin.getLogger());
        plugin.getServer().getMessenger().registerIncomingPluginChannel(plugin, CHANNEL, bridge);
        GateConsole.info(plugin.getLogger(), "Staff command bridge listening on " + CHANNEL + ".");
    }

    @Override
    public void onPluginMessageReceived(String channel, Player carrier, byte[] message) {
        if (!CHANNEL.equals(channel)) {
            return;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(message))) {
            String subChannel = in.readUTF();
            if (!COMMAND_REQUEST.equals(subChannel)) {
                return;
            }
            String executorId = in.readUTF();
            String executorName = in.readUTF();
            String line = in.readUTF();
            execute(executorId, executorName, line);
        } catch (IOException | RuntimeException malformed) {
            rejected++;
            if (rejected % REPORT_EVERY == 1) {
                GateConsole.debug(logger, "Discarded " + rejected + " malformed staff frames: " + malformed);
            }
        }
    }

    private void execute(String executorId, String executorName, String line) {
        if (!allowed(line)) {
            GateConsole.debug(logger, "Refused a forwarded command: " + line);
            return;
        }
        Bukkit.getScheduler().runTask(plugin, () -> {
            Player executor = localPlayer(executorId);
            if (executor != null) {
                executor.performCommand(line);
                return;
            }
            // The staff member is on another backend: the command still has to act on this one.
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), line);
            GateConsole.debug(logger, "Ran /" + line + " for " + executorName + " (remote executor).");
        });
    }

    private static Player localPlayer(String executorId) {
        if (executorId.isEmpty()) {
            return null;
        }
        try {
            Player player = Bukkit.getPlayer(UUID.fromString(executorId));
            return player != null && player.isOnline() ? player : null;
        } catch (IllegalArgumentException notAUuid) {
            return null;
        }
    }

    private static boolean allowed(String line) {
        if (line.isEmpty()) {
            return false;
        }
        int space = line.indexOf(' ');
        String name = (space < 0 ? line : line.substring(0, space)).toLowerCase(Locale.ROOT);
        return ALLOWED.contains(name);
    }
}
