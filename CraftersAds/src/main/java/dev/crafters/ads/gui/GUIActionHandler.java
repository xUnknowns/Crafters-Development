package dev.crafters.ads.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryClickEvent;

@FunctionalInterface
public interface GUIActionHandler {
    void handle(Player player, CraftersAdsHolder holder, String target, InventoryClickEvent event);
}
