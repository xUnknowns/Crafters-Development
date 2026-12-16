package dev.xunknown.craftersban.listeners;

import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

public class PlayerJoinListener implements Listener {
    private final CraftersBan plugin;

    @Inject
    public PlayerJoinListener(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        if (plugin.getBackendNetworkBridge() != null) {
            plugin.getBackendNetworkBridge().flushPendingMessages(event.getPlayer());
        }

        if (plugin.getConfigManager().isUpdateCheckerEnabled()
                && plugin.getConfigManager().isUpdateCheckerNotifyOnJoin()
                && plugin.getUpdateChecker() != null
                && plugin.getUpdateChecker().isUpdateAvailable()
                && dev.xunknown.craftersban.utils.UpdateChecker.canReceiveUpdateNotice(event.getPlayer())) {
            plugin.getMessageManager().sendComponent(
                    event.getPlayer(),
                    "updates.available",
                    "%craftersban_current_version%", plugin.getUpdateChecker().getCurrentVersion(),
                    "%craftersban_new_version%", plugin.getUpdateChecker().getLatestVersion(),
                    "%craftersban_update_url%", plugin.getUpdateChecker().getUpdateUrl());
        }
    }
}
