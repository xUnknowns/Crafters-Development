package dev.xunknown.craftersban.managers;

import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Manages players who are currently shadow-banned.
 * Shadow-banned players can play normally, but their chat is hidden from others,
 * and they cannot drop items, pickup items, or damage other players.
 */
public class ShadowBanManager {
    
    // Uses a ConcurrentHashMap key set for thread-safe operations
    private final Set<UUID> shadowBannedPlayers = ConcurrentHashMap.newKeySet();

    @Inject
    public ShadowBanManager(CraftersBan plugin) {
    }

    /**
     * Checks if a player is currently shadow-banned.
     * @param uuid The UUID of the player.
     * @return true if the player is shadow-banned, false otherwise.
     */
    public boolean isShadowBanned(UUID uuid) {
        return shadowBannedPlayers.contains(uuid);
    }

    /**
     * Adds a player to the shadow-ban list.
     * @param uuid The UUID of the player.
     * @return true if added, false if they were already shadow-banned.
     */
    public boolean addShadowBan(UUID uuid) {
        return shadowBannedPlayers.add(uuid);
    }

    /**
     * Removes a player from the shadow-ban list.
     * @param uuid The UUID of the player.
     * @return true if removed, false if they were not shadow-banned.
     */
    public boolean removeShadowBan(UUID uuid) {
        return shadowBannedPlayers.remove(uuid);
    }
}
