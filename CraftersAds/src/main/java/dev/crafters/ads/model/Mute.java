package dev.crafters.ads.model;

import java.util.UUID;

public class Mute {
    private final UUID uuid;
    private final long expiresAt;
    private final String reason;

    public Mute(UUID uuid, long expiresAt, String reason) {
        this.uuid = uuid;
        this.expiresAt = expiresAt;
        this.reason = reason;
    }

    public UUID getUuid() {
        return uuid;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public String getReason() {
        return reason;
    }

    public boolean isExpired() {
        return expiresAt != -1 && System.currentTimeMillis() >= expiresAt;
    }
}
