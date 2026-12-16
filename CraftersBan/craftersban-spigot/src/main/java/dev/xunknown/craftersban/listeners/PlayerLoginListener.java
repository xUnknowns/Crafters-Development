package dev.xunknown.craftersban.listeners;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.managers.MessageManager;


import com.google.inject.Inject;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.event.player.PlayerQuitEvent;

public class PlayerLoginListener implements Listener {
    private final CraftersBan plugin;
    private final PunishmentRepository punishmentRepository;
    private final MessageManager messageManager;

    @Inject
    public PlayerLoginListener(
        CraftersBan plugin,
        PunishmentRepository punishmentRepository,
        MessageManager messageManager
    ) {
        this.plugin = plugin;
        this.punishmentRepository = punishmentRepository;
        this.messageManager = messageManager;
    }


    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID playerUuid = event.getUniqueId();
        String playerName = event.getName();
        String playerIp = event.getAddress().getHostAddress();

        // 1. Update IP in async
        punishmentRepository.upsertPlayerIp(playerUuid, playerName, playerIp);

        // 2. Check for active Bans (Ultra-fast via Caffeine Cache inside Repository)
        Punishment ban = punishmentRepository.getActivePunishment(playerUuid, PunishmentType.BAN);
        if (ban != null) {
            event.disallow(
                AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                messageManager.getKickScreenComponent(ban.isPermanent() ? "ban" : "ban.temp", ban)
            );
            return;
        }

        // 3. Check for active IP Bans
        Punishment ipBan = punishmentRepository.getActivePunishmentByIp(playerIp, PunishmentType.IP_BAN);
        if (ipBan != null) {
            event.disallow(
                AsyncPlayerPreLoginEvent.Result.KICK_BANNED,
                messageManager.getKickScreenComponent(ipBan.isPermanent() ? "ipban" : "ipban.temp", ipBan)
            );
            return;
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onPlayerLogin(PlayerLoginEvent event) {
        Player player = event.getPlayer();
        String serverName = plugin.getConfigManager().getServerName();
        boolean bypass = player.hasPermission("craftersban.lockdown.bypass");
        boolean allowed;
        if (plugin.getLockdownManager() instanceof dev.xunknown.craftersban.gate.RustLockdownManager rustLockdown) {
            String ip = event.getAddress() != null ? event.getAddress().getHostAddress() : "";
            allowed = rustLockdown.canLogin(ip, serverName, bypass);
        } else {
            allowed = bypass || (!plugin.getLockdownManager().isGlobalLockdown()
                    && !plugin.getLockdownManager().isServerLocked(serverName));
        }
        if (!allowed) {
            event.disallow(
                PlayerLoginEvent.Result.KICK_OTHER,
                messageManager.getKickScreenComponent("lockdown", null)
            );
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.syncDiscordPlayerState(player, true));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        boolean isProtected = player.isOp() || player.hasPermission("craftersban.player.protect");
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (plugin.getBanGate() != null) {
                plugin.getBanGate().recordPlayerSeen(
                        player.getUniqueId(), player.getName(), false, isProtected);
            }
        });
    }


}
