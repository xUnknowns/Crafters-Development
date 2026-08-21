package dev.xunknown.craftersfastauth.session;

/*
 * Adapted from FastLogin (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 */

import dev.xunknown.craftersfastauth.crypto.ClientPublicKey;

import java.util.UUID;

/**
 * Represents an active premium login session for a connecting player.
 * Stored by IP:port while the player goes through encryption handshake.
 */
public class PremiumSession {

    private final String username;
    private final byte[] verifyToken;
    private final ClientPublicKey clientPublicKey;
    private final boolean registeredInAuth;
    private final String serverId;

    private volatile boolean verifiedPremium = false;
    private volatile UUID premiumUuid = null;
    private volatile String realUsername = null;

    public PremiumSession(String username, byte[] verifyToken, ClientPublicKey clientPublicKey, boolean registeredInAuth, String serverId) {
        this.username = username;
        this.verifyToken = verifyToken.clone();
        this.clientPublicKey = clientPublicKey;
        this.registeredInAuth = registeredInAuth;
        this.serverId = serverId;
    }

    public String getUsername() {
        return username;
    }

    public byte[] getVerifyToken() {
        return verifyToken.clone();
    }

    public ClientPublicKey getClientPublicKey() {
        return clientPublicKey;
    }

    public String getServerId() {
        return serverId;
    }

    /** Whether the player has a registered account in CraftersLogin */
    public boolean isRegisteredInAuth() {
        return registeredInAuth;
    }

    /** Set to true after Mojang session server confirms the player is premium */
    public synchronized void setVerifiedPremium(boolean verified) {
        this.verifiedPremium = verified;
    }

    public synchronized boolean isVerifiedPremium() {
        return verifiedPremium;
    }

    public synchronized void setPremiumUuid(UUID uuid) {
        this.premiumUuid = uuid;
    }

    public synchronized UUID getPremiumUuid() {
        return premiumUuid;
    }

    public synchronized void setRealUsername(String realUsername) {
        this.realUsername = realUsername;
    }

    /** The real (Mojang-confirmed) username — may differ in capitalization */
    public synchronized String getRealUsername() {
        return realUsername != null ? realUsername : username;
    }
}
