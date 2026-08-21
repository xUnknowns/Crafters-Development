package com.craftersstaff.proxy.shared;

import java.util.UUID;

public class StaffState {
    private final UUID uuid;
    private String playerName;
    private boolean staffMode;
    private boolean vanished;
    private boolean frozen;
    private String lastServer;
    private long lastUpdate;

    public StaffState(UUID uuid, String playerName) {
        this.uuid = uuid;
        this.playerName = playerName;
        this.staffMode = false;
        this.vanished = false;
        this.frozen = false;
        this.lastServer = "";
        this.lastUpdate = System.currentTimeMillis();
    }

    public UUID getUuid() { return uuid; }
    public String getPlayerName() { return playerName; }
    public void setPlayerName(String playerName) { this.playerName = playerName; }

    public boolean isStaffMode() { return staffMode; }
    public void setStaffMode(boolean staffMode) { this.staffMode = staffMode; this.lastUpdate = System.currentTimeMillis(); }

    public boolean isVanished() { return vanished; }
    public void setVanished(boolean vanished) { this.vanished = vanished; this.lastUpdate = System.currentTimeMillis(); }

    public boolean isFrozen() { return frozen; }
    public void setFrozen(boolean frozen) { this.frozen = frozen; this.lastUpdate = System.currentTimeMillis(); }

    public String getLastServer() { return lastServer; }
    public void setLastServer(String lastServer) { this.lastServer = lastServer; this.lastUpdate = System.currentTimeMillis(); }

    public long getLastUpdate() { return lastUpdate; }
}
