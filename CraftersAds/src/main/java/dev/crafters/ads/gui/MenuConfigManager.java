package dev.crafters.ads.gui;

import dev.crafters.ads.CraftersAds;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

public class MenuConfigManager {

    private final CraftersAds plugin;
    private FileConfiguration menusConfig;

    public MenuConfigManager(CraftersAds plugin) {
        this.plugin = plugin;
    }

    public void load() {
        File file = new File(plugin.getDataFolder(), "menus.yml");
        if (!file.exists()) {
            plugin.saveResource("menus.yml", false);
        }
        menusConfig = YamlConfiguration.loadConfiguration(file);
    }

    public FileConfiguration getConfig() {
        return menusConfig;
    }

    public Inventory createInventory(CraftersAdsHolder holder, String menuKey) {
        ConfigurationSection section = menusConfig.getConfigurationSection(menuKey);
        if (section == null) return Bukkit.createInventory(holder, 27, Component.text("Missing Menu"));

        String title = section.getString("title", menuKey);
        int size = section.getInt("size", 27);

        return Bukkit.createInventory(holder, size, MiniMessage.miniMessage().deserialize(title));
    }

    public void fillInventory(Inventory inv, String menuKey) {
        ConfigurationSection section = menusConfig.getConfigurationSection(menuKey + ".filler");
        if (section != null) {
            String matName = section.getString("material", "GRAY_STAINED_GLASS_PANE");
            Material mat = Material.matchMaterial(matName);
            if (mat == null) mat = Material.GRAY_STAINED_GLASS_PANE;

            if (mat != Material.AIR) {
                ItemStack filler = new ItemStack(mat);
                ItemMeta meta = filler.getItemMeta();
                if (meta != null) {
                    String name = section.getString("name", " ");
                    meta.displayName(MiniMessage.miniMessage().deserialize(name));
                    filler.setItemMeta(meta);
                }
                for (int i = 0; i < inv.getSize(); i++) {
                    inv.setItem(i, filler);
                }
            }
        }
    }

    public ItemStack buildItem(String menuKey, String itemKey, String valuePlaceholder) {
        ConfigurationSection section = menusConfig.getConfigurationSection(menuKey + ".items." + itemKey);
        if (section == null) return null;

        String matName = section.getString("material", "STONE");
        Material mat = Material.matchMaterial(matName);
        if (mat == null) mat = Material.STONE;

        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String name = section.getString("name", itemKey);
        meta.displayName(MiniMessage.miniMessage().deserialize(name));

        List<String> loreStr = section.getStringList("lore");
        List<Component> lore = new ArrayList<>();
        String actualValue = (valuePlaceholder == null || valuePlaceholder.isEmpty()) ? "Not configured" : valuePlaceholder;

        for (String line : loreStr) {
            line = line.replace("%value%", actualValue);
            lore.add(MiniMessage.miniMessage().deserialize(line));
        }
        if (!lore.isEmpty()) {
            meta.lore(lore);
        }
        item.setItemMeta(meta);

        String action = section.getString("action");
        String target = section.getString("target");
        
        // Save the keys to NBT using ItemUtil
        ItemUtil.setAction(item, action, target, menuKey);

        return item;
    }

    public int getSlot(String menuKey, String itemKey) {
        return menusConfig.getInt(menuKey + ".items." + itemKey + ".slot", 0);
    }
}
