package dev.crafters.ads.listener;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.menus.ConfigMenu;
import dev.crafters.ads.manager.AdManager;
import dev.crafters.ads.model.AdSession;
import dev.crafters.ads.model.ChatInputSession;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

public class ChatInputListener implements Listener {

    private final CraftersAds plugin;
    private final AdManager adManager;
    private final Map<UUID, ChatInputSession> pendingInputs = new HashMap<>();

    public ChatInputListener(CraftersAds plugin, AdManager adManager) {
        this.plugin = plugin;
        this.adManager = adManager;
    }

    public void addSession(ChatInputSession session) {
        pendingInputs.put(session.getPlayer(), session);
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();

        if (!pendingInputs.containsKey(uuid)) return;

        event.setCancelled(true);
        ChatInputSession inputSession = pendingInputs.remove(uuid);

        if (inputSession.isExpired()) {
            player.sendMessage(MiniMessage.miniMessage().deserialize(plugin.getConfig().getString("messages.errors.input-timeout", "<red>Timeout")));
            return;
        }

        String message = event.getMessage();

        if (message.equalsIgnoreCase("cancel")) {
            player.sendMessage(MiniMessage.miniMessage().deserialize(plugin.getConfig().getString("messages.input.cancelled", "<yellow>Cancelled")));
            reopenConfigMenu(player);
            return;
        }

        AdSession adSession = adManager.getSession(uuid);
        if (adSession == null) return;

        // Apply input to session based on fieldTarget
        String fieldTarget = inputSession.getFieldTarget();
        switch (fieldTarget) {
            case "message":
                int maxLength = plugin.getConfig().getInt("settings.max-message-length", 256);
                if (message.length() > maxLength) {
                    player.sendMessage(MiniMessage.miniMessage().deserialize(plugin.getConfig().getString("messages.errors.message-too-long", "<red>Too long.").replace("%max%", String.valueOf(maxLength))));
                    pendingInputs.put(uuid, inputSession); // Restore session so they can try again
                    return;
                }
                adSession.setMessage(message);
                break;
            case "duration":
                // In a real scenario, validate against tiers here.
                adSession.setDurationRaw(message);
                break;
            case "color":
                adSession.setColor(message);
                break;
            case "title":
                adSession.setTitle(message);
                break;
        }

        String successMsg = plugin.getConfig().getString("messages.input.success", "<green>Saved!")
                .replace("%field%", fieldTarget)
                .replace("%value%", message);
        player.sendMessage(MiniMessage.miniMessage().deserialize(successMsg));

        reopenConfigMenu(player);
    }

    private void reopenConfigMenu(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            AdSession adSession = adManager.getSession(player.getUniqueId());
            if (adSession != null) {
                new ConfigMenu(plugin, adSession).open(player);
            }
        });
    }
}
