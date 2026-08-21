package dev.xunknown.crafterslogin.models;

public enum SpawnType {
    JOIN("Location when joining"),
    FIRST_JOIN("Location when joining for the first time"),
    AUTH("Location when authenticating"),
    RESPAWN("Location when respawning");

    private final String description;

    SpawnType(String description) {
        this.description = description;
    }

    public String getDescription() {
        return description;
    }
}
