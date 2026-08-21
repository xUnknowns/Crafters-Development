package dev.xunknown.crafterslogin.encryption;

import com.comphenix.protocol.events.PacketContainer;

import java.security.KeyPair;

/**
 * Holds the transient RSA handshake state for a premium player
 * that is mid-verification (between LOGIN_START cancellation and
 * the re-injection that follows a successful Mojang session check).
 */
public class PendingVerification {

    /** RSA key pair generated for this individual connection. */
    public final KeyPair keyPair;

    /** Random 4-byte challenge we sent to the client inside ENCRYPTION_BEGIN. */
    public final byte[] verifyToken;

    /** Epoch-ms timestamp used to expire stale entries. */
    public final long timestamp;

    /** Client IP captured at LOGIN_START time (for logging / future IP-lock). */
    public final String ip;

    /**
     * Original LOGIN_START packet captured before we cancelled it.
     * Re-injected into the server pipeline after a successful Mojang verification
     * so the server sends LOGIN_SUCCESS and the player enters the world normally.
     */
    public final PacketContainer originalLoginStart;

    public final String username;

    public PendingVerification(KeyPair keyPair, byte[] verifyToken,
                               String ip, PacketContainer originalLoginStart, String username) {
        this.keyPair = keyPair;
        this.verifyToken = verifyToken;
        this.timestamp = System.currentTimeMillis();
        this.ip = ip;
        this.originalLoginStart = originalLoginStart;
        this.username = username;
    }

    /** Entries expire after 30 s to avoid memory leaks from dropped connections. */
    public boolean isExpired() {
        return System.currentTimeMillis() - timestamp > 30_000L;
    }
}
