package dev.xunknown.crafterslogin.models;

import java.util.UUID;

public class SessionData {
    private UUID uuid;
    private String sessionToken;
    private String ip;
    private long createdAt;
    private long expiresAt;

    public SessionData() {}

    public SessionData(UUID uuid, String sessionToken, String ip, long createdAt, long expiresAt) {
        this.uuid = uuid;
        this.sessionToken = sessionToken;
        this.ip = ip;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public UUID getUuid() { return uuid; }
    public void setUuid(UUID uuid) { this.uuid = uuid; }

    public String getSessionToken() { return sessionToken; }
    public void setSessionToken(String sessionToken) { this.sessionToken = sessionToken; }

    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }

    public long getCreatedAt() { return createdAt; }
    public void setCreatedAt(long createdAt) { this.createdAt = createdAt; }

    public long getExpiresAt() { return expiresAt; }
    public void setExpiresAt(long expiresAt) { this.expiresAt = expiresAt; }

    public boolean isExpired() {
        return System.currentTimeMillis() > expiresAt;
    }
}
