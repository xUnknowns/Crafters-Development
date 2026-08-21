package dev.xunknown.craftersban.listeners;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRepository;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public class PlayerJoinListener implements Listener {
    private final CraftersBan plugin;
    private final PunishmentRepository punishmentRepository;

    public PlayerJoinListener(CraftersBan plugin, PunishmentRepository punishmentRepository) {
        this.plugin = plugin;
        this.punishmentRepository = punishmentRepository;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (event.getPlayer().getAddress() == null) {
            return;
        }

        String ip = event.getPlayer().getAddress().getAddress().getHostAddress();
        String name = event.getPlayer().getName();
        java.util.UUID uuid = event.getPlayer().getUniqueId();

        org.bukkit.Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            punishmentRepository.upsertPlayerIp(uuid, name, ip);
        });

        if (plugin.getBackendNetworkBridge() != null) {
            plugin.getBackendNetworkBridge().flushPendingMessages(event.getPlayer());
        }
    }
}

