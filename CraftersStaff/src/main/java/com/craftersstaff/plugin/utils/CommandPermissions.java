package com.craftersstaff.plugin.utils;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Permission helper ensuring console and server operators (OP) always retain access to
 * commands without needing explicit individual permission nodes, while requiring valid
 * permissions for non-OP players.
 */
public final class CommandPermissions {

    private CommandPermissions() {
        throw new AssertionError("No instances.");
    }

    /** Returns {@code true} if sender is console, OP, admin, or holds any listed node. */
    public static boolean has(CommandSender sender, String... permissions) {
        if (!(sender instanceof Player) || sender.isOp() || sender.hasPermission("craftersstaff.admin")) {
            return true;
        }
        return hasAnyNode(sender, permissions);
    }

    /** Returns {@code true} if sender is console, OP, or explicitly holds a listed node. */
    public static boolean hasDirect(CommandSender sender, String... permissions) {
        if (!(sender instanceof Player) || sender.isOp()) {
            return true;
        }
        return hasAnyNode(sender, permissions);
    }

    private static boolean hasAnyNode(CommandSender sender, String... permissions) {
        for (String perm : permissions) {
            if (perm != null && !perm.isEmpty() && sender.hasPermission(perm)) {
                return true;
            }
        }
        return false;
    }
}
