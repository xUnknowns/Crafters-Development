package com.craftersstaff.plugin.network;

import org.bukkit.entity.Player;

import java.util.concurrent.CompletableFuture;

/**
 * Isolated stub for the removed pre-1.13 Spigot/BungeeCord {@code "BungeeCord"} transport.
 *
 * <p>Minecraft 1.16+ on Paper/Purpur communicates exclusively via the CraftersGate-backed pipeline.
 * This class is retained only as an unmounted guard so it cannot run in production.</p>
 */
@Deprecated
public final class LegacyMessenger implements StaffMessenger {

    public LegacyMessenger() {
        throw new UnsupportedOperationException(
                "Legacy BungeeCord transport is no longer supported; CraftersStaff requires Paper/Purpur 1.16+ and CraftersGate.");
    }

    @Override
    public CompletableFuture<Void> sendStaffModeUpdate(Player player, boolean inStaffMode) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> sendStaffBroadcast(String permission, String message, boolean includeServerName) {
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void registerChannels() {
        throw new UnsupportedOperationException("LegacyMessenger is disabled.");
    }

    @Override
    public void unregisterChannels() {
    }
}
