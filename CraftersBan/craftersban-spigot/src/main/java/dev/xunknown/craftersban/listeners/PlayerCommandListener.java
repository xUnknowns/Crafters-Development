package dev.xunknown.craftersban.listeners;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.LockdownManager;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

public class PlayerCommandListener implements Listener {
    private final CraftersBan plugin;
    private final LockdownManager lockdownManager;

    @Inject
    public PlayerCommandListener(CraftersBan plugin, LockdownManager lockdownManager) {
        this.plugin = plugin;
        this.lockdownManager = lockdownManager;
    }

    @EventHandler
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        if (lockdownManager.isGlobalLockdown() && !event.getPlayer().hasPermission("craftersban.bypass")) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.getMessageManager().getRawString("lockdown.commands-disabled"));
            return;
        }

        String serverName = plugin.getConfigManager().getServerName();
        if (lockdownManager.isServerLocked(serverName) && !event.getPlayer().hasPermission("craftersban.bypass")) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.getMessageManager().getRawString("lockdown.commands-disabled"));
            return;
        }

        // Mute bypass check
        dev.xunknown.craftersban.api.models.Punishment mute = plugin.getPunishmentRepository().getActivePunishment(event.getPlayer().getUniqueId(), dev.xunknown.craftersban.api.models.PunishmentType.MUTE);
        if (mute != null) {
            if (!plugin.getConfigManager().isChatCommandBlockingEnabled()) return;
            String cmd = event.getMessage().split(" ")[0].toLowerCase();
            java.util.List<String> blockedCommands = plugin.getConfigManager().getMutedBlockedCommands();
            if (blockedCommands.contains(cmd)) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(plugin.getMessageManager().getRawString("mute.blocked-message",
                    "%craftersban_reason%", mute.getReason() != null ? mute.getReason() : "N/A",
                    "%craftersban_duration%", dev.xunknown.craftersban.utils.TimeFormatter.formatRemaining(mute.getEnd()))
                );
            }
        }
    }
}
