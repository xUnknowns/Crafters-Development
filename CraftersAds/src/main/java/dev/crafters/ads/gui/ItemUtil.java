package dev.crafters.ads.gui;

import dev.crafters.ads.CraftersAds;
import org.bukkit.NamespacedKey;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

public class ItemUtil {

    private static NamespacedKey actionKey;
    private static NamespacedKey targetKey;
    private static NamespacedKey menuKey;

    public static void init(CraftersAds plugin) {
        actionKey = new NamespacedKey(plugin, "action");
        targetKey = new NamespacedKey(plugin, "target");
        menuKey = new NamespacedKey(plugin, "menu");
    }

    public static ItemStack setAction(ItemStack item, String action, String target, String menu) {
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (action != null) meta.getPersistentDataContainer().set(actionKey, PersistentDataType.STRING, action);
            if (target != null) meta.getPersistentDataContainer().set(targetKey, PersistentDataType.STRING, target);
            if (menu != null) meta.getPersistentDataContainer().set(menuKey, PersistentDataType.STRING, menu);
            item.setItemMeta(meta);
        }
        return item;
    }

    public static String getAction(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(actionKey, PersistentDataType.STRING);
    }

    public static String getTarget(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(targetKey, PersistentDataType.STRING);
    }

    public static String getMenu(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        return item.getItemMeta().getPersistentDataContainer().get(menuKey, PersistentDataType.STRING);
    }
}
