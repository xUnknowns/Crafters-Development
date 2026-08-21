package dev.crafters.ads.model;

import java.util.UUID;

public class AdSession {
    private final UUID owner;
    private String message;
    private String durationRaw;
    private String tier;
    private String color;
    private String title;
    private boolean discord;
    private final long sessionStartedAt;

    public AdSession(UUID owner) {
        this.owner = owner;
        this.sessionStartedAt = System.currentTimeMillis();
        this.discord = false;
    }

    public UUID getOwner() { return owner; }
    
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    
    public String getDurationRaw() { return durationRaw; }
    public void setDurationRaw(String durationRaw) { this.durationRaw = durationRaw; }
    
    public String getTier() { return tier; }
    public void setTier(String tier) { this.tier = tier; }
    
    public String getColor() { return color; }
    public void setColor(String color) { this.color = color; }
    
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    
    public boolean isDiscord() { return discord; }
    public void setDiscord(boolean discord) { this.discord = discord; }
    
    public long getSessionStartedAt() { return sessionStartedAt; }

    public boolean isComplete() {
        return message != null && !message.isEmpty() && durationRaw != null && !durationRaw.isEmpty() && tier != null;
    }
}
