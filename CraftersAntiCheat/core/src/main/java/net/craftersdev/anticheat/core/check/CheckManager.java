package net.craftersdev.anticheat.core.check;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.ICheck;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.data.PlayerDataManager;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public class CheckManager {

    private final Map<String, ICheck> checksByName = Collections.synchronizedMap(new LinkedHashMap<>());

    public void register(ICheck check) {
        checksByName.put(check.getName(), check);
    }

    public void unregister(String name) {
        checksByName.remove(name);
    }

    public List<ICheck> getChecks() {
        return new ArrayList<>(checksByName.values());
    }

    public Optional<ICheck> getCheck(String name) {
        return Optional.ofNullable(checksByName.get(name));
    }

    public Collection<ICheck> getChecksByCategory(CheckCategory cat) {
        List<ICheck> result = new ArrayList<>();
        for (ICheck check : checksByName.values()) {
            if (check.getCategory() == cat) {
                result.add(check);
            }
        }
        return result;
    }

    public void tickAll(PlayerDataManager pdm) {
        Collection<? extends IPlayerData> allPlayers = pdm.all();
        for (IPlayerData data : allPlayers) {
            for (ICheck check : checksByName.values()) {
                if (check.isEnabled() && check instanceof AbstractCheck abs) {
                    try {
                        abs.onTick(data);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    public int size() {
        return checksByName.size();
    }

    public void clear() {
        checksByName.clear();
    }
}
