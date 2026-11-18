package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
@SuppressWarnings("deprecation")

public class PlayerActionsMenuManager implements Listener {

    private final CraftersStaffPlugin plugin;
    private final Map<UUID, Player> targetMap = new HashMap<>();

    public PlayerActionsMenuManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
    }

    private FileConfiguration getMenuConfig() {
        return plugin.getConfigManager().getConfig("menus/player_actions");
    }

    /** Returns the translated menu title prefix (before %player_name%) for comparison. */
    private String getMenuTitlePrefix() {
        String raw = getMenuConfig().getString("menu-title", "<#f5b841><b>Actions:</b> <white>%player_name%</white>");
        String[] parts = raw.split("%player_name%");
        return ColorUtils.translate(parts[0]).trim();
    }

    public void openMenu(Player staff, Player target) {
        FileConfiguration menuConfig = getMenuConfig();
        String title = ColorUtils.translate(
                menuConfig.getString("menu-title", "<#f5b841><b>Actions:</b> <white>%player_name%</white>")
                        .replace("%player_name%", target.getName()));
        int size = menuConfig.getInt("size", 27);

        Inventory inv = Bukkit.createInventory(null, size, title);

        // Frame: items.filler keeps the same key name used by every other menu.
        ConfigurationSection decorationSection = menuConfig.getConfigurationSection("items.filler");
        if (decorationSection != null) {
            String matName = decorationSection.getString("material", "BLACK_STAINED_GLASS_PANE");
            Material decorationMaterial;
            try {
                decorationMaterial = Material.valueOf(matName);
            } catch (IllegalArgumentException e) {
                decorationMaterial = Material.BLACK_STAINED_GLASS_PANE;
            }
            String decorationName = ColorUtils.translate(decorationSection.getString("name", " "));
            List<Integer> slots = decorationSection.getIntegerList("slots");

            ItemStack decoration = new ItemStack(decorationMaterial);
            ItemMeta decorationMeta = decoration.getItemMeta();
            if (decorationMeta != null) {
                decorationMeta.setDisplayName(decorationName);
                decoration.setItemMeta(decorationMeta);
            }
            for (int slot : slots) {
                if (slot >= 0 && slot < size) inv.setItem(slot, decoration);
            }
        }

        // Add action items
        ConfigurationSection itemsSection = menuConfig.getConfigurationSection("items");
        if (itemsSection != null) {
            for (String key : itemsSection.getKeys(false)) {
                ConfigurationSection itemSection = itemsSection.getConfigurationSection(key);
                if (itemSection == null || !itemSection.contains("slot")) continue; // filler has "slots", not "slot"
                Material material;
                try {
                    material = Material.valueOf(itemSection.getString("material", "STONE"));
                } catch (IllegalArgumentException e) {
                    material = Material.STONE;
                }
                String name = ColorUtils.translate(itemSection.getString("name", key));
                List<String> lore = new ArrayList<>();
                for (String line : itemSection.getStringList("lore")) {
                    lore.add(ColorUtils.translate(line));
                }
                int slot = itemSection.getInt("slot", 0);

                ItemStack item = new ItemStack(material);
                ItemMeta meta = item.getItemMeta();
                if (meta != null) {
                    meta.setDisplayName(name);
                    meta.setLore(lore);
                    item.setItemMeta(meta);
                }
                if (slot >= 0 && slot < size) inv.setItem(slot, item);
            }
        }

        targetMap.put(staff.getUniqueId(), target);
        staff.openInventory(inv);
    }

    /** Checks if the given inventory title belongs to this menu. */
    private boolean isOurMenu(String title) {
        String prefix = getMenuTitlePrefix();
        return title.startsWith(prefix);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        if (isOurMenu(event.getView().getTitle())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player staff = (Player) event.getWhoClicked();

        if (!isOurMenu(event.getView().getTitle())) return;

        // Always cancelled: no item can be taken out of the menu.
        event.setCancelled(true);

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        Player target = targetMap.get(staff.getUniqueId());
        if (target == null || !target.isOnline()) {
            staff.sendMessage(plugin.getConfigManager().getMessage("menu-actions.target-offline"));
            staff.closeInventory();
            targetMap.remove(staff.getUniqueId());
            return;
        }

        FileConfiguration menuConfig = getMenuConfig();
        int slot = event.getSlot();

        // Freeze action
        if (slot == menuConfig.getInt("items.freeze.slot", 10)) {
            staff.closeInventory();
            boolean frozen = !plugin.getStaffManager().isFrozen(target);
            if (frozen) {
                plugin.getStaffManager().setFrozen(target, true, staff.getName());
                staff.sendMessage(plugin.getConfigManager().getMessage("freeze.frozen")
                        .replace("%craftersstaff_target%", target.getName()));
            } else {
                plugin.getStaffManager().setFrozen(target, false);
                staff.sendMessage(plugin.getConfigManager().getMessage("freeze.unfrozen")
                        .replace("%craftersstaff_target%", target.getName()));
            }
            targetMap.remove(staff.getUniqueId());
        }
        // Teleport action
        else if (slot == menuConfig.getInt("items.teleport.slot", 12)) {
            staff.closeInventory();
            staff.teleport(target.getLocation());
            staff.sendMessage(plugin.getConfigManager().getMessage("freeze.staff-notify-teleport")
                    .replace("%player_name%", target.getName()));
            targetMap.remove(staff.getUniqueId());
        }
        // View Inventory action
        else if (slot == menuConfig.getInt("items.inventory.slot", 14)) {
            staff.closeInventory();
            staff.openInventory(target.getInventory());
            targetMap.remove(staff.getUniqueId());
        }
        // Kill action
        else if (slot == menuConfig.getInt("items.kill.slot", 16)) {
            staff.closeInventory();
            target.setHealth(0.0);
            staff.sendMessage(plugin.getConfigManager().getMessage("menu-actions.kill-success")
                    .replace("%craftersstaff_target%", target.getName()));
            targetMap.remove(staff.getUniqueId());
        }
        // Ban action
        else if (slot == menuConfig.getInt("items.ban.slot", 22)) {
            staff.closeInventory();
            executeBan(staff, target);
            targetMap.remove(staff.getUniqueId());
        }
    }

    private void executeBan(Player staff, Player target) {
        String targetName = target.getName();
        boolean banned = false;

        if (Bukkit.getPluginManager().getPlugin("LiteBans") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ban " + targetName + " Banned by staff - Permanent");
            banned = true;
        } else if (Bukkit.getPluginManager().getPlugin("LibertyBans") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "libertybans ban " + targetName + " Banned by staff - Permanent");
            banned = true;
        } else if (Bukkit.getPluginManager().getPlugin("AdvancedBan") != null) {
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "ban " + targetName + " Banned by staff - Permanent");
            banned = true;
        }

        if (banned) {
            staff.sendMessage(plugin.getConfigManager().getMessage("menu-actions.ban-success")
                    .replace("%craftersstaff_target%", targetName));
        } else {
            ConsoleUtil.warn(plugin, "No ban plugin is installed, so " + targetName + " was not banned.");
            staff.sendMessage(plugin.getConfigManager().getMessage("menu-actions.ban-no-plugin"));
        }
    }
}
