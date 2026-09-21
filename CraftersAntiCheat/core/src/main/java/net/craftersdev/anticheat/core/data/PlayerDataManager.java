package net.craftersdev.anticheat.core.data;

import net.craftersdev.anticheat.api.data.IPlayerData;

import java.util.Collection;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class PlayerDataManager {

    private final ConcurrentHashMap<UUID, IPlayerData> playerMap = new ConcurrentHashMap<>();

    public IPlayerData getOrCreate(UUID uuid, String name) {
        return playerMap.computeIfAbsent(uuid, id -> new PlayerData(id, name));
    }

    public void remove(UUID uuid) {
        playerMap.remove(uuid);
    }

    public Optional<IPlayerData> get(UUID uuid) {
        return Optional.ofNullable(playerMap.get(uuid));
    }

    public Collection<IPlayerData> all() {
        return playerMap.values();
    }

    public int size() {
        return playerMap.size();
    }

    public void clear() {
        playerMap.clear();
    }
}
