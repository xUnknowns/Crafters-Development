package dev.xunknown.craftersban.listeners;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.player.PlayerDropItemEvent;

/**
 * Handles all event-based restrictions for shadow-banned players.
 *
 * <p>Uses modern Paper APIs:
 * <ul>
 *   <li>{@code io.papermc.paper.event.player.AsyncChatEvent} (replaces deprecated {@code AsyncPlayerChatEvent})</li>
 *   <li>{@code EntityPickupItemEvent} (replaces deprecated {@code PlayerPickupItemEvent})</li>
 * </ul>
 */
public class ShadowBanListener implements Listener {

    private final CraftersBan plugin;

    @Inject
    public ShadowBanListener(CraftersBan plugin) {
        this.plugin = plugin;
    }

    /**
     * Silently cancels chat messages from shadow-banned players and echoes
     * the message back to them so they appear to have spoken normally.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        if (!plugin.getShadowBanManager().isShadowBanned(player.getUniqueId())) return;

        // Suppress from all recipients
        event.setCancelled(true);

        // Echo back so the player thinks their message went through
        String plainText = PlainTextComponentSerializer.plainText().serialize(event.message());
        player.sendMessage(plugin.getMessageManager().parseComponent(plugin.getMessageManager().getRawString("shadowban.chat-format", "%craftersban_player%", player.getName(), "%craftersban_message%", plainText)));

        // Log to console for staff review
        plugin.getLogger().info("[ShadowBan] " + player.getName() + " said: " + plainText);
    }

    /**
     * Prevents shadow-banned players from dealing damage to other entities.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        Player damager = (Player) event.getDamager();
        if (plugin.getShadowBanManager().isShadowBanned(damager.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /**
     * Prevents shadow-banned players from dropping items.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onPlayerDropItem(PlayerDropItemEvent event) {
        if (plugin.getShadowBanManager().isShadowBanned(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    /**
     * Prevents shadow-banned players from picking up items.
     * Uses {@link EntityPickupItemEvent} (Paper ≥ 1.13) instead of the
     * deprecated {@code PlayerPickupItemEvent}.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onEntityPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player)) return;
        Player player = (Player) event.getEntity();
        if (plugin.getShadowBanManager().isShadowBanned(player.getUniqueId())) {
            event.setCancelled(true);
        }
    }
}

