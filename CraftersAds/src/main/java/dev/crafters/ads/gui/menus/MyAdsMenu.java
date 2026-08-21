package dev.crafters.ads.gui.menus;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.CraftersAdsHolder;
import dev.crafters.ads.gui.ItemUtil;
import dev.crafters.ads.gui.MenuConfigManager;
import dev.crafters.ads.model.Ad;
import dev.crafters.ads.storage.AdRepository;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;

public class MyAdsMenu extends CraftersAdsHolder {

    private final CraftersAds plugin;
    private final AdRepository repository;
    private final int page;

    public MyAdsMenu(CraftersAds plugin, AdRepository repository, int page) {
        this.plugin = plugin;
        this.repository = repository;
        this.page = page;
    }

    public void open(Player player) {
        MenuConfigManager cm = plugin.getMenuConfigManager();
        
        // We still need to replace %page% in the title
        ConfigurationSection section = cm.getConfig().getConfigurationSection("myads-menu");
        String title = section.getString("title", "My Ads").replace("%page%", String.valueOf(page));
        int size = section.getInt("size", 54);
        
        Inventory inv = org.bukkit.Bukkit.createInventory(this, size, MiniMessage.miniMessage().deserialize(title));
        setInventory(inv);

        cm.fillInventory(inv, "myads-menu");

        List<Ad> ads = repository.getAdsByOwner(player.getUniqueId(), page, 36);
        
        int slot = 0;
        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");
        for (Ad ad : ads) {
            if (slot >= 36) break;

            String stateKey = ad.getStatus().name().toLowerCase();
            String matName = cm.getConfig().getString("myads-menu.ad-item.states." + stateKey + ".material", "STONE");
            Material mat = Material.matchMaterial(matName);
            if (mat == null) mat = Material.STONE;

            ItemStack adItem = new ItemStack(mat);
            ItemMeta meta = adItem.getItemMeta();
            
            String nameStr = cm.getConfig().getString("myads-menu.ad-item.states." + stateKey + ".name", stateKey);
            meta.displayName(MiniMessage.miniMessage().deserialize(nameStr));
            
            List<String> loreTemplate = cm.getConfig().getStringList("myads-menu.ad-item.lore");
            List<Component> lore = new ArrayList<>();
            for (String line : loreTemplate) {
                line = line.replace("%message%", ad.getMessage() != null ? ad.getMessage() : "");
                line = line.replace("%tier%", ad.getTier() != null ? ad.getTier() : "");
                line = line.replace("%date%", sdf.format(new Date(ad.getCreatedAt())));
                line = line.replace("%status%", nameStr); // Unparsed name for simplicity, actually should not contain tags if we replace raw text, but minimessage handles it.
                long timeLeft = ad.getExpiresAt() - System.currentTimeMillis();
                line = line.replace("%time_left%", timeLeft > 0 ? (timeLeft / 60000) + "m" : "0m");
                lore.add(MiniMessage.miniMessage().deserialize(line));
            }
            meta.lore(lore);
            adItem.setItemMeta(meta);
            
            ItemUtil.setAction(adItem, "view_ad", ad.getId(), "myads");
            inv.setItem(slot++, adItem);
        }

        // Pagination buttons
        if (page > 1) {
            ItemStack prev = cm.buildItem("myads-menu", "prev-page", null);
            if (prev != null) inv.setItem(cm.getSlot("myads-menu", "prev-page"), prev);
        }

        int totalAds = repository.getTotalAdsByOwner(player.getUniqueId());
        if (page * 36 < totalAds) {
            ItemStack next = cm.buildItem("myads-menu", "next-page", null);
            if (next != null) inv.setItem(cm.getSlot("myads-menu", "next-page"), next);
        }

        // Back button
        ItemStack back = cm.buildItem("myads-menu", "back", null);
        if (back != null) inv.setItem(cm.getSlot("myads-menu", "back"), back);

        player.openInventory(inv);
    }
}
