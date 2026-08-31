package dev.xunknown.craftersban.listeners;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.core.repository.CachedPunishmentRepository;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.UUID;

public class PlayerQuitListener implements Listener {

    private final CraftersBan plugin;

    @Inject
    public PlayerQuitListener(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        UUID playerUuid = event.getPlayer().getUniqueId();
        String playerUuidStr = playerUuid.toString();

        CachedPunishmentRepository cachedRepo =
            (CachedPunishmentRepository) plugin.getPunishmentRepository();

        // Invalidate per-player cache entries on logout to prevent stale data
        cachedRepo.invalidateLocalCache(playerUuidStr, PunishmentType.BAN);
        cachedRepo.invalidateLocalCache(playerUuidStr, PunishmentType.MUTE);

        if (event.getPlayer().getAddress() != null) {
            String ip = event.getPlayer().getAddress().getAddress().getHostAddress();
            cachedRepo.invalidateLocalCache(ip, PunishmentType.IP_BAN);
            cachedRepo.invalidateLocalCache(ip, PunishmentType.IP_MUTE);
        }
    }
}
