package dev.xunknown.craftersfastauth.task;

/*
 * Adapted from FastLogin NameCheckTask + JoinManagement (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 *
 * Runs asynchronously when a player's LOGIN_START packet is intercepted.
 * Decides: request premium encryption or start a normal cracked session.
 */

import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.events.PacketEvent;
import dev.xunknown.craftersfastauth.CraftersFastAuth;
import dev.xunknown.craftersfastauth.crypto.ClientPublicKey;
import dev.xunknown.craftersfastauth.listener.LoginSource;
import dev.xunknown.craftersfastauth.session.PremiumSession;
import org.bukkit.entity.Player;

import java.util.logging.Logger;

public class NameCheckTask implements Runnable {

    private final CraftersFastAuth plugin;
    private final Player player;
    private final String username;
    private final PacketEvent packetEvent;
    private final LoginSource loginSource;

    public NameCheckTask(CraftersFastAuth plugin, Player player, String username,
                         PacketEvent packetEvent, LoginSource loginSource) {
        this.plugin = plugin;
        this.player = player;
        this.username = username;
        this.packetEvent = packetEvent;
        this.loginSource = loginSource;
    }

    @Override
    public void run() {
        try {
            processLogin();
        } finally {
            ProtocolLibrary.getProtocolManager()
                    .getAsynchronousManager()
                    .signalPacketTransmission(packetEvent);
        }
    }

    private void processLogin() {
        Logger log = plugin.getLogger();

        // ── Step 1: Check if the player is registered AND premium in CraftersLogin ──
        boolean isPremium;
        try {
            isPremium = plugin.getBridge().isRegisteredAndPremium(username);
        } catch (Exception e) {
            log.warning("[NameCheck] Error checking " + username + ": " + e.getMessage());
            startCrackedSession(false);
            return;
        }

        if (isPremium) {
            // Existing premium account: request Mojang encryption
            log.info("[NameCheck] " + username + " is marked premium → requesting encryption");
            requestPremiumEncryption(true);
            return;
        }

        // ── Step 2: New player — check Mojang to see if they have a premium account ──
        // This handles auto-register for new players using /premium later
        // For now, just let CraftersLogin handle them as cracked
        boolean registered = plugin.getBridge().isRegistered(username);
        log.info("[NameCheck] " + username + " is not marked premium → cracked session (registered=" + registered + ")");
        startCrackedSession(registered);
    }

    private void requestPremiumEncryption(boolean registered) {
        String serverId;
        try {
            serverId = loginSource.enableOnlineMode();
        } catch (Exception ex) {
            plugin.getLogger().warning("[NameCheck] Cannot send encryption packet to " + username
                    + " — falling back to cracked: " + ex.getMessage());
            startCrackedSession(registered);
            return;
        }

        byte[] verifyToken = loginSource.getVerifyToken();
        ClientPublicKey clientKey = loginSource.getClientPublicKey();

        PremiumSession session = new PremiumSession(username, verifyToken, clientKey, registered, serverId);
        plugin.putSession(player.getAddress(), session);

        // Cancel the original packet — we'll send a fake one after encryption succeeds
        synchronized (packetEvent.getAsyncMarker().getProcessingLock()) {
            packetEvent.setCancelled(true);
        }
    }

    private void startCrackedSession(boolean registered) {
        // No session stored → ProtocolLib releases the packet normally → Bukkit handles cracked login
        // CraftersLogin will ask the player for /login or /register as usual
    }
}
