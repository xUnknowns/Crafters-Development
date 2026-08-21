package dev.crafters.ads.gui.menus;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.CraftersAdsHolder;
import dev.crafters.ads.gui.MenuConfigManager;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class MainMenu extends CraftersAdsHolder {

    private final CraftersAds plugin;

    public MainMenu(CraftersAds plugin) {
        this.plugin = plugin;
    }

    public void open(Player player) {
        MenuConfigManager configManager = plugin.getMenuConfigManager();
        Inventory inv = configManager.createInventory(this, "main-menu");
        setInventory(inv);

        configManager.fillInventory(inv, "main-menu");

        ItemStack configItem = configManager.buildItem("main-menu", "config", null);
        if (configItem != null) inv.setItem(configManager.getSlot("main-menu", "config"), configItem);

        ItemStack myAdsItem = configManager.buildItem("main-menu", "myads", null);
        if (myAdsItem != null) inv.setItem(configManager.getSlot("main-menu", "myads"), myAdsItem);

        player.openInventory(inv);
    }
}
