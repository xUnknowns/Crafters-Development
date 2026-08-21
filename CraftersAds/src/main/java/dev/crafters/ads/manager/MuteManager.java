package dev.crafters.ads.manager;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.model.Mute;
import org.bukkit.Bukkit;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class MuteManager {

    private final CraftersAds plugin;
    private final Map<UUID, Mute> muteCache = new HashMap<>();

    public MuteManager(CraftersAds plugin) {
        this.plugin = plugin;
    }

    public boolean isMuted(UUID uuid) {
        Mute mute = muteCache.get(uuid);
        if (mute == null) {
            mute = plugin.getRepository().getMute(uuid);
            if (mute != null) {
                muteCache.put(uuid, mute);
            }
        }
        
        if (mute != null) {
            if (mute.isExpired()) {
                unmute(uuid);
                return false;
            }
            return true;
        }
        return false;
    }

    public Mute getMute(UUID uuid) {
        isMuted(uuid); // Refresh cache and check expiration
        return muteCache.get(uuid);
    }

    public void mute(UUID uuid, long durationMillis, String reason) {
        long expiresAt = durationMillis == -1 ? -1 : System.currentTimeMillis() + durationMillis;
        Mute mute = new Mute(uuid, expiresAt, reason);
        muteCache.put(uuid, mute);
        
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            plugin.getRepository().mutePlayer(uuid, expiresAt, reason);
        });
    }

    public void unmute(UUID uuid) {
        muteCache.remove(uuid);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            plugin.getRepository().unmutePlayer(uuid);
        });
    }
}
