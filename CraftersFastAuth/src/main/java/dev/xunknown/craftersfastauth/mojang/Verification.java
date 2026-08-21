package dev.xunknown.craftersfastauth.mojang;

import java.util.UUID;

/**
 * Represents a successful Mojang session verification response.
 */
public class Verification {
    private UUID id;
    private String name;

    public Verification(UUID id, String name) {
        this.id = id;
        this.name = name;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }
}
