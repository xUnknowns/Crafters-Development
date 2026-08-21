package dev.xunknown.craftersfastauth.crypto;

/*
 * Adapted from FastLogin (MIT License)
 * Copyright (c) 2015-2024 games647 and contributors
 */

import java.security.PublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.StringJoiner;

/**
 * Holds the client's public key sent during 1.19+ login handshake.
 */
public class ClientPublicKey {

    private final Instant expiry;
    private final PublicKey key;
    private final byte[] signature;

    public ClientPublicKey(Instant expiry, PublicKey key, byte[] signature) {
        this.expiry = expiry;
        this.key = key;
        this.signature = signature;
    }

    public static ClientPublicKey of(Instant expiry, PublicKey key, byte[] signature) {
        return new ClientPublicKey(expiry, key, signature);
    }

    public Instant expiry() { return expiry; }
    public PublicKey key()   { return key; }
    public byte[] signature(){ return signature; }

    public boolean isExpired(Instant verifyTimestamp) {
        return !verifyTimestamp.isBefore(expiry);
    }

    @Override
    public String toString() {
        return new StringJoiner(", ", ClientPublicKey.class.getSimpleName() + '[', "]")
                .add("expiry=" + expiry)
                .add("key=" + Base64.getEncoder().encodeToString(key.getEncoded()))
                .add("signature=" + Base64.getEncoder().encodeToString(signature))
                .toString();
    }
}
