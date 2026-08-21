package dev.crafters.ads.gui.menus;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.CraftersAdsHolder;
import dev.crafters.ads.gui.MenuConfigManager;
import dev.crafters.ads.model.AdSession;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class ConfigMenu extends CraftersAdsHolder {

    private final CraftersAds plugin;
    private final AdSession session;

    public ConfigMenu(CraftersAds plugin, AdSession session) {
        this.plugin = plugin;
        this.session = session;
    }

    public void open(Player player) {
        MenuConfigManager cm = plugin.getMenuConfigManager();
        Inventory inv = cm.createInventory(this, "config-menu");
        setInventory(inv);

        cm.fillInventory(inv, "config-menu");

        setField(inv, cm, "field-message", session.getMessage());
        setField(inv, cm, "field-duration", session.getDurationRaw());
        setField(inv, cm, "field-color", session.getColor());
        setField(inv, cm, "field-title", session.getTitle());
        setField(inv, cm, "field-discord", session.isDiscord() ? "Enabled" : "Disabled");

        setField(inv, cm, "preview", null);
        
        String confirmKey = session.isComplete() ? "confirm" : "confirm-disabled";
        setField(inv, cm, confirmKey, null);
        
        setField(inv, cm, "back", null);
        setField(inv, cm, "discard", null);

        player.openInventory(inv);
    }

    private void setField(Inventory inv, MenuConfigManager cm, String key, String value) {
        ItemStack item = cm.buildItem("config-menu", key, value);
        if (item != null) {
            inv.setItem(cm.getSlot("config-menu", key), item);
        }
    }
}
