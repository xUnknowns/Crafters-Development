package dev.crafters.ads.gui.menus;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.CraftersAdsHolder;
import dev.crafters.ads.gui.ItemUtil;
import dev.crafters.ads.gui.MenuConfigManager;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

public class ConfirmCancelMenu extends CraftersAdsHolder {

    private final CraftersAds plugin;
    private final String adId;

    public ConfirmCancelMenu(CraftersAds plugin, String adId) {
        this.plugin = plugin;
        this.adId = adId;
    }

    public void open(Player player) {
        MenuConfigManager cm = plugin.getMenuConfigManager();
        Inventory inv = cm.createInventory(this, "confirm-cancel-menu");
        setInventory(inv);

        cm.fillInventory(inv, "confirm-cancel-menu");

        ItemStack yes = cm.buildItem("confirm-cancel-menu", "confirm-yes", null);
        if (yes != null) {
            ItemUtil.setAction(yes, "cancel_ad_confirmed", adId, "confirm_cancel");
            inv.setItem(cm.getSlot("confirm-cancel-menu", "confirm-yes"), yes);
        }

        ItemStack no = cm.buildItem("confirm-cancel-menu", "confirm-no", null);
        if (no != null) {
            inv.setItem(cm.getSlot("confirm-cancel-menu", "confirm-no"), no);
        }

        player.openInventory(inv);
    }
}
