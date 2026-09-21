package dev.xunknown.craftersban.listeners;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;

import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

/**
 * Intercepts chat events to enforce the word filter configured in {@code config.yml}.
 *
 * <p>Uses {@link AsyncChatEvent} (Paper's modern Adventure-based event) instead
 * of the deprecated {@code AsyncPlayerChatEvent}.
 */
public class AsyncPlayerChatListener implements Listener {

    private final CraftersBan plugin;

    @Inject
    public AsyncPlayerChatListener(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerChat(AsyncChatEvent event) {
        // Mute / IP-mute checks are handled by PlayerLoginListener (LOWEST priority).
        // This listener only applies the word filter if configured.
        java.util.List<String> blockedWordsList =
            plugin.getConfigManager().getChatFilterBlockedWords();

        if (blockedWordsList.isEmpty()) return;

        String plain = PlainTextComponentSerializer.plainText().serialize(event.message()).toLowerCase();

        for (String word : blockedWordsList) {
            if (!word.isEmpty() && plain.contains(word.toLowerCase())) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(
                    plugin.getMessageManager().getRawString("mutechat.blocked"));
                return;
            }
        }
    }
}

