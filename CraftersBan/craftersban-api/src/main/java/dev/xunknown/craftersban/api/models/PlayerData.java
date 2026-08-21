package dev.xunknown.craftersban.api.models;

import java.util.UUID;

/**
 * Represents a known player record in the CraftersBan system.
 * Contains the last-known name and IP for a given UUID.
 */
public class PlayerData {

    private final UUID uuid;
    private final String name;
    private final String ip;
    private final long lastSeen;

    public PlayerData(UUID uuid, String name, String ip, long lastSeen) {
        this.uuid = uuid;
        this.name = name;
        this.ip = ip;
        this.lastSeen = lastSeen;
    }

    /** The player's unique Mojang UUID. */
    public UUID getUuid() {
        return uuid;
    }

    /** The player's last known in-game name. */
    public String getName() {
        return name;
    }

    /** The player's last known IPv4/IPv6 address. */
    public String getIp() {
        return ip;
    }

    /** Epoch milliseconds (UTC) of the player's last connection. */
    public long getLastSeen() {
        return lastSeen;
    }

    @Override
    public String toString() {
        return "PlayerData{uuid=" + uuid + ", name='" + name + "', ip='" + ip + "'}";
    }
}
