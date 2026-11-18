package com.craftersstaff.proxy.shared;

import java.util.List;

/**
 * Mirror of the command names declared in {@code commands.yml}.
 *
 * <p>The proxy cannot read a backend file, so the catalogue is repeated here. Every entry reuses a
 * permission that {@code plugin.yml} already declares: no new permission is introduced, which
 * keeps the Bukkit contract of the satellite untouched.</p>
 *
 * <p>{@link Target} is the only decision the proxy makes. When an argument names a player, the
 * command is forwarded to the backend that hosts <em>that</em> player, not to the one the staff
 * member is standing on. That is what turns a per-server command into a network command.</p>
 */
public final class StaffCommands {

    /** What the proxy has to resolve before forwarding a command. */
    public enum Target {
        /** No argument: the command runs where the executor is. */
        NONE,
        /** First argument is a player name: forward to that player's backend when it is online. */
        PLAYER,
        /** First argument is a player name, but the command opens a GUI on the executor's server. */
        LOCAL_PLAYER
    }

    /**
     * One proxy command.
     *
     * @param name       the literal the proxy registers
     * @param aliases    aliases copied from {@code commands.yml}
     * @param permission permission already declared in {@code plugin.yml}
     * @param target     how the first argument is resolved
     */
    public record Definition(String name, List<String> aliases, String permission, Target target) {

        public boolean wantsPlayer() {
            return target != Target.NONE;
        }

        /** Whether the player argument is looked up across the whole network. */
        public boolean isGlobal() {
            return target == Target.PLAYER;
        }
    }

    public static final List<Definition> ALL = List.of(
            new Definition("staff", List.of("s", "mod"), "craftersstaff.use", Target.NONE),
            new Definition("freeze", List.of(), "craftersstaff.freeze", Target.PLAYER),
            new Definition("unfreeze", List.of(), "craftersstaff.freeze", Target.PLAYER),
            new Definition("vanish", List.of("v"), "craftersstaff.vanish", Target.NONE),
            new Definition("clearchat", List.of("clear", "cc"), "craftersstaff.clearchat", Target.NONE),
            new Definition("inspect", List.of(), "craftersstaff.inspect", Target.LOCAL_PLAYER),
            new Definition("invsee", List.of(), "craftersstaff.invsee", Target.LOCAL_PLAYER),
            new Definition("note", List.of(), "craftersstaff.note", Target.PLAYER),
            new Definition("craftersstaff", List.of("cs"), "craftersstaff.use", Target.NONE),
            new Definition("report", List.of(), "craftersstaff.report", Target.PLAYER),
            new Definition("stafflist", List.of("slist"), "craftersstaff.use", Target.NONE),
            new Definition("staffchat", List.of("sc"), "craftersstaff.chat", Target.NONE),
            new Definition("freezerchat", List.of(), "craftersstaff.freezerchat", Target.PLAYER));

    /** Sub-commands offered for {@code /craftersstaff}. */
    public static final List<String> ROOT_SUGGESTIONS = List.of("info", "reload", "help");

    private StaffCommands() {
        throw new AssertionError("No instances.");
    }
}
