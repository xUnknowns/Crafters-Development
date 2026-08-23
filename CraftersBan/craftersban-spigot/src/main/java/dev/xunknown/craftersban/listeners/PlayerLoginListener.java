package dev.xunknown.craftersban.listeners;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.utils.TimeFormatter;

import com.google.inject.Inject;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerLoginEvent;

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
        if ((plugin.getLockdownManager().isGlobalLockdown() || plugin.getLockdownManager().isServerLocked(serverName)) && !player.hasPermission("craftersban.lockdown.bypass")) {
            // ... (keep lockdown logic simple for now)
            event.disallow(
                PlayerLoginEvent.Result.KICK_OTHER,
                messageManager.getKickScreenComponent("lockdown", null) // Needs an actual component builder for lockdown
            );
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        UUID playerUuid = player.getUniqueId();
        if (player.getAddress() == null) {
            return;
        }
        String playerIp = player.getAddress().getAddress().getHostAddress();

        // Check for active Mutes
        Punishment mute = punishmentRepository.getActivePunishment(playerUuid, PunishmentType.MUTE);
        if (mute != null) {
            String blockedMessage = messageManager.get(
                "mute.blocked-message",
                "%craftersban_reason%", mute.getReason(),
                "%craftersban_duration%", TimeFormatter.formatRemaining(mute.getEnd())
            );
            event.setCancelled(true);
            player.sendMessage(blockedMessage);
            return;
        }

        // Check for active IP Mutes
        Punishment ipMute = punishmentRepository.getActivePunishmentByIp(playerIp, PunishmentType.IP_MUTE);
        if (ipMute != null) {
            String blockedMessage = messageManager.get(
                "ipmute.blocked-message",
                "%craftersban_reason%", ipMute.getReason(),
                "%craftersban_duration%", TimeFormatter.formatRemaining(ipMute.getEnd())
            );
            event.setCancelled(true);
            player.sendMessage(blockedMessage);
            return;
        }

        if (plugin.getLockdownManager().isChatMuted() && !player.hasPermission("craftersban.chat.bypass")) {
            event.setCancelled(true);
            player.sendMessage(messageManager.get("mutechat.blocked"));
        }
    }
}
