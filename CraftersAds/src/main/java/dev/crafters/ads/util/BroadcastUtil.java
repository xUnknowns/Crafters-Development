package dev.crafters.ads.util;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.model.Ad;
import me.clip.placeholderapi.PlaceholderAPI;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

public class BroadcastUtil {

    public static void broadcastAd(CraftersAds plugin, Ad ad) {
        OfflinePlayer owner = Bukkit.getOfflinePlayer(ad.getOwner());
        
        String broadcastFormat = plugin.getConfig().getString("broadcast.format", "");
        boolean hoverEnabled = plugin.getConfig().getBoolean("broadcast.owner-hover.enabled", true);
        String hoverTemplate = plugin.getConfig().getString("broadcast.owner-hover.template", "");

        String hoverText = "";
        if (hoverEnabled && !hoverTemplate.isEmpty()) {
            if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
                hoverText = PlaceholderAPI.setPlaceholders(owner, hoverTemplate);
                // Convert real newlines to MiniMessage <newline> to ensure hover format doesn't break
                hoverText = hoverText.replace("\n", "<newline>");
                // Escape single quotes inside hoverText to prevent breaking the MiniMessage hover syntax
                hoverText = hoverText.replace("'", "\\'");
            } else {
                hoverText = hoverTemplate; // Fallback
            }
        }

        // Replace internal placeholders on the main broadcast format
        String finalFormat = broadcastFormat.replace("%craftersads_owner_hover%", hoverText);
        
        // These placeholders are replaced manually here before passing to PAPI (or PAPI will resolve them if Expansion is ready)
        // For safety, we replace the core message and color here so they don't get parsed as PAPI placeholders accidentally
        finalFormat = finalFormat.replace("%craftersads_message%", ad.getMessage());
        finalFormat = finalFormat.replace("%craftersads_color%", ad.getColor() != null && !ad.getColor().isEmpty() ? ad.getColor() : plugin.getConfig().getString("settings.default-color", "#FFFFFF"));
        finalFormat = finalFormat.replace("%craftersads_tier%", ad.getTier());

        // Parse with MiniMessage
        Component messageComponent = MiniMessage.miniMessage().deserialize(finalFormat);

        // Broadcast to server
        Bukkit.getServer().sendMessage(messageComponent);
    }
}
