package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import com.google.inject.Inject;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

public class AsyncPlayerChatListener implements Listener {
    private final CraftersLogin plugin;

    @Inject
    public AsyncPlayerChatListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerChat(AsyncPlayerChatEvent event) {
        if (!plugin.getConfig().getBoolean("restrictions.block-chat", true)) {
            return;
        }

        if (plugin.isPlayerAuthenticated(event.getPlayer())) {
            return;
        }

        event.setCancelled(true);
        event.getPlayer().sendMessage(plugin.getMessageManager().getMessage("restrictions.not-authenticated-chat"));
    }
}
