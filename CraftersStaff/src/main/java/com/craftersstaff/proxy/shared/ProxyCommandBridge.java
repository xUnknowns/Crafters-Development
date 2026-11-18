package com.craftersstaff.proxy.shared;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Executes CraftersStaff commands from the proxy.
 *
 * <p>When CraftersStaff is installed on the proxy only, the proxy knows the network but owns no
 * world; the backends own the world but no catalogue. This bridge joins both halves: it resolves
 * the arguments with proxy data, then ships one {@code COMMAND_REQUEST} frame to the backend that
 * has to run it. CraftersStaff (if it is local) or CraftersGate (always, on a backend) executes the
 * line and reports nothing back, because the command's own feedback already travels through the
 * existing chat channels.</p>
 */
public final class ProxyCommandBridge {

    /** Sub-channel understood by the backend side of the satellite. */
    public static final String COMMAND_REQUEST = "COMMAND_REQUEST";

    /** A command line longer than this is a mistake, not a command. */
    private static final int MAX_LINE = 512;

    private static final int MAX_SUGGESTIONS = 32;

    private final ProxyNetwork network;

    public ProxyCommandBridge(ProxyNetwork network) {
        this.network = network;
    }

    public ProxyNetwork network() {
        return network;
    }

    /**
     * Forwards one command to the backend that has to execute it.
     *
     * @param definition   the catalogue entry the executor picked
     * @param executor     who typed it
     * @param executorName name to show in the backend log line
     * @param args         raw arguments, aliases already expanded to the canonical name
     * @return whether a backend accepted the frame
     */
    public boolean execute(StaffCommands.Definition definition, UUID executor, String executorName, String[] args) {
        if (definition.wantsPlayer() && args.length == 0) {
            network.notify(executor, "Usage: /" + definition.name() + " <player>");
            return false;
        }

        String line = line(definition.name(), args);
        if (line.length() > MAX_LINE) {
            network.notify(executor, "That command is too long.");
            return false;
        }

        String server = null;
        if (definition.isGlobal() && args.length > 0) {
            UUID target = network.findOnline(args[0]);
            if (target != null) {
                server = network.serverOf(target);
            }
        }
        if (server == null) {
            server = network.serverOf(executor);
        }
        if (server == null) {
            network.notify(executor, "You are not connected to a backend server.");
            return false;
        }

        byte[] payload = encode(executor, executorName, line);
        if (payload == null) {
            network.warn("Could not build the frame for /" + line);
            return false;
        }
        if (!network.sendToServer(server, payload)) {
            network.notify(executor, "Server " + server + " is not available right now.");
            return false;
        }
        return true;
    }

    /** Player names of the whole network matching what has been typed, sorted and capped. */
    public List<String> suggestPlayers(String remaining) {
        String prefix = remaining == null ? "" : remaining.toLowerCase(Locale.ROOT);
        List<String> names = new ArrayList<>();
        for (UUID id : network.onlinePlayers()) {
            String name = network.nameOf(id);
            if (!name.isEmpty() && name.toLowerCase(Locale.ROOT).startsWith(prefix)) {
                names.add(name);
            }
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names.size() > MAX_SUGGESTIONS ? names.subList(0, MAX_SUGGESTIONS) : names;
    }

    /** Sub-commands of {@code /craftersstaff} matching what has been typed. */
    public List<String> suggestRoot(String remaining) {
        String prefix = remaining == null ? "" : remaining.toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String candidate : StaffCommands.ROOT_SUGGESTIONS) {
            if (candidate.startsWith(prefix)) {
                matches.add(candidate);
            }
        }
        return matches;
    }

    /** Builds the wire payload of one forwarded command. */
    public static byte[] encode(UUID executor, String executorName, String line) {
        try (ByteArrayOutputStream buffer = new ByteArrayOutputStream();
             DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeUTF(COMMAND_REQUEST);
            out.writeUTF(executor == null ? "" : executor.toString());
            out.writeUTF(executorName == null ? "" : executorName);
            out.writeUTF(line);
            return buffer.toByteArray();
        } catch (IOException impossible) {
            return null;
        }
    }

    /** Rebuilds the line the backend will receive, without the leading slash. */
    public static String line(String name, String[] args) {
        if (args == null || args.length == 0) {
            return name;
        }
        StringBuilder builder = new StringBuilder(name);
        for (String arg : args) {
            builder.append(' ').append(arg);
        }
        return builder.toString();
    }
}
