package dev.crafters.ads.model;

import java.util.UUID;

public class Ad {
    private String id;
    private UUID owner;
    private String message;
    private String tier;
    private String color;
    private String title;
    private boolean discord;
    private long createdAt;
    private long expiresAt;
    private AdStatus status;

    public Ad(String id, UUID owner, String message, String tier, String color, String title, boolean discord, long createdAt, long expiresAt, AdStatus status) {
        this.id = id;
        this.owner = owner;
        this.message = message;
        this.tier = tier;
        this.color = color;
        this.title = title;
        this.discord = discord;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.status = status;
    }

    public String getId() { return id; }
    public UUID getOwner() { return owner; }
    public String getMessage() { return message; }
    public String getTier() { return tier; }
    public String getColor() { return color; }
    public String getTitle() { return title; }
    public boolean isDiscord() { return discord; }
    public long getCreatedAt() { return createdAt; }
    public long getExpiresAt() { return expiresAt; }
    public AdStatus getStatus() { return status; }
    
    public void setStatus(AdStatus status) { this.status = status; }
}
