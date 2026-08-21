package dev.crafters.ads.model;

import java.util.UUID;

public class ChatInputSession {
    private final UUID player;
    private final String fieldTarget;
    private final long expiresAt;

    public ChatInputSession(UUID player, String fieldTarget, long timeoutSeconds) {
        this.player = player;
        this.fieldTarget = fieldTarget;
        this.expiresAt = System.currentTimeMillis() + (timeoutSeconds * 1000);
    }

    public UUID getPlayer() { return player; }
    public String getFieldTarget() { return fieldTarget; }
    public long getExpiresAt() { return expiresAt; }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAt;
    }
}
