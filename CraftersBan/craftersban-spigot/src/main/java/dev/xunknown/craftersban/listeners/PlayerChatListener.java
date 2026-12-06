package dev.xunknown.craftersban.listeners;

import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.utils.TimeFormatter;
import io.papermc.paper.event.player.AsyncChatEvent;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

import java.util.UUID;

public class PlayerChatListener implements Listener {
    private final CraftersBan plugin;
    private final PunishmentRepository punishmentRepository;
    private final MessageManager messageManager;

    @Inject
    public PlayerChatListener(
        CraftersBan plugin,
        PunishmentRepository punishmentRepository,
        MessageManager messageManager
    ) {
        this.plugin = plugin;
        this.punishmentRepository = punishmentRepository;
        this.messageManager = messageManager;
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
            String blockedMessage = messageManager.getRawString(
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
            String blockedMessage = messageManager.getRawString(
                "ipmute.blocked-message",
                "%craftersban_reason%", ipMute.getReason(),
                "%craftersban_duration%", TimeFormatter.formatRemaining(ipMute.getEnd())
            );
            event.setCancelled(true);
            player.sendMessage(blockedMessage);
            return;
        }

        boolean chatAllowed;
        if (plugin.getLockdownManager() instanceof dev.xunknown.craftersban.gate.RustLockdownManager rustLockdown) {
            chatAllowed = rustLockdown.canChat(playerUuid, "", player.hasPermission("craftersban.chat.bypass"), true);
        } else {
            chatAllowed = player.hasPermission("craftersban.chat.bypass") || !plugin.getLockdownManager().isChatMuted();
        }
        if (!chatAllowed) {
            event.setCancelled(true);
            messageManager.sendComponent(player, "mutechat.blocked");
        }
    }
}
