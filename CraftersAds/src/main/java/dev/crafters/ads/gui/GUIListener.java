package dev.crafters.ads.gui;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.HashMap;
import java.util.Map;

public class GUIListener implements Listener {

    private final Map<String, GUIActionHandler> handlers = new HashMap<>();

    public void registerHandler(String action, GUIActionHandler handler) {
        handlers.put(action, handler);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof CraftersAdsHolder)) return;

        CraftersAdsHolder holder = (CraftersAdsHolder) event.getInventory().getHolder();
        event.setCancelled(true); // Rule: Never take items from menus

        if (event.getClickedInventory() == null) return;
        if (event.getClickedInventory().getHolder() != holder) return; // Ignore clicks in own inventory

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        String action = ItemUtil.getAction(clicked);
        if (action == null || action.equals("noop")) return;

        GUIActionHandler handler = handlers.get(action);
        if (handler == null) return;

        String target = ItemUtil.getTarget(clicked);
        handler.handle((Player) event.getWhoClicked(), holder, target, event);
    }
}
