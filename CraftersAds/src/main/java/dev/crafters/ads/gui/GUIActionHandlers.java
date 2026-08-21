package dev.crafters.ads.gui;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.menus.ConfigMenu;
import dev.crafters.ads.gui.menus.ConfirmCancelMenu;
import dev.crafters.ads.gui.menus.MainMenu;
import dev.crafters.ads.gui.menus.MyAdsMenu;
import dev.crafters.ads.listener.ChatInputListener;
import dev.crafters.ads.manager.AdManager;
import dev.crafters.ads.model.AdSession;
import dev.crafters.ads.model.ChatInputSession;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;

public class GUIActionHandlers {

    public static void registerAll(CraftersAds plugin, GUIListener listener, AdManager adManager, ChatInputListener chatListener) {
        
        listener.registerHandler("open_config", (player, holder, target, event) -> {
            AdSession session = adManager.getOrCreateSession(player.getUniqueId());
            new ConfigMenu(plugin, session).open(player);
        });

        listener.registerHandler("open_myads", (player, holder, target, event) -> {
            new MyAdsMenu(plugin, plugin.getRepository(), 1).open(player);
        });

        listener.registerHandler("request_input", (player, holder, target, event) -> {
            player.closeInventory();
            ChatInputSession inputSession = new ChatInputSession(player.getUniqueId(), target, 60);
            chatListener.addSession(inputSession);
            String prompt = plugin.getConfig().getString("messages.input.prompt", "Type the value for %field% in chat.")
                    .replace("%field%", target);
            player.sendMessage(MiniMessage.miniMessage().deserialize(prompt));
        });

        listener.registerHandler("toggle_field", (player, holder, target, event) -> {
            if ("discord".equals(target)) {
                AdSession session = adManager.getSession(player.getUniqueId());
                if (session != null) {
                    session.setDiscord(!session.isDiscord());
                    // Re-open config menu to refresh
                    new ConfigMenu(plugin, session).open(player);
                }
            }
        });

        listener.registerHandler("preview", (player, holder, target, event) -> {
            // Simplified preview for now
            AdSession session = adManager.getSession(player.getUniqueId());
            if (session != null && session.getMessage() != null) {
                player.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Preview: <white>" + session.getMessage()));
            } else {
                player.sendMessage(MiniMessage.miniMessage().deserialize("<red>No message to preview."));
            }
        });

        listener.registerHandler("confirm_publish", (player, holder, target, event) -> {
            AdSession session = adManager.getSession(player.getUniqueId());
            if (session != null && session.isComplete()) {
                player.closeInventory();
                adManager.createAndPublish(player, session);
            }
        });

        listener.registerHandler("navigate_back", (player, holder, target, event) -> {
            if ("main".equals(target)) {
                new MainMenu(plugin).open(player);
            } else if ("myads".equals(target)) {
                new MyAdsMenu(plugin, plugin.getRepository(), 1).open(player);
            }
        });

        listener.registerHandler("discard_session", (player, holder, target, event) -> {
            adManager.removeSession(player.getUniqueId());
            new MainMenu(plugin).open(player);
        });

        listener.registerHandler("view_ad", (player, holder, target, event) -> {
            if (event.getCurrentItem() != null && event.getCurrentItem().getType() == Material.LIME_CONCRETE) {
                new ConfirmCancelMenu(plugin, target).open(player);
            }
        });

        listener.registerHandler("change_page", (player, holder, target, event) -> {
            if (holder instanceof MyAdsMenu) {
                // Not perfectly generic page tracking in this simple implementation
                new MyAdsMenu(plugin, plugin.getRepository(), "next".equals(target) ? 2 : 1).open(player);
            }
        });

        listener.registerHandler("cancel_ad_confirmed", (player, holder, target, event) -> {
            player.closeInventory();
            adManager.cancelAd(player, target);
        });
    }
}
