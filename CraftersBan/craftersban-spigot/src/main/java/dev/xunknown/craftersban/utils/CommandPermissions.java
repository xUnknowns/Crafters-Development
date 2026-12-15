package dev.xunknown.craftersban.utils;

import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * Shared permission guard ensuring server operators (OP) and console always retain full access
 * to commands without requiring explicit per-node grants, while blocking non-OP players who lack
 * the required permission.
 */
public final class CommandPermissions {

    private CommandPermissions() {
        throw new AssertionError("No instances.");
    }

    /** Returns {@code true} if sender is console, OP, holds admin wildcard, or holds any listed node. */
    public static boolean has(CommandSender sender, String... permissions) {
        if (!(sender instanceof Player) || sender.isOp() || sender.hasPermission("craftersban.admin")) {
            return true;
        }
        return hasAnyNode(sender, permissions);
    }

    /** Returns {@code true} if sender is console, OP, or explicitly holds at least one listed node. */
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
