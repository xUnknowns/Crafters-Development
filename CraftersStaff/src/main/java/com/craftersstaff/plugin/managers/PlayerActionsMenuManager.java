package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.plugin.utils.StaffMenuHolder;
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
import java.util.List;
@SuppressWarnings("deprecation")

public class PlayerActionsMenuManager implements Listener {

    private final CraftersStaffPlugin plugin;

    public PlayerActionsMenuManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    private FileConfiguration getMenuConfig() {
        return plugin.getConfigManager().getConfig("menus/player_actions");
    }

    public void openMenu(Player staff, Player target) {
        FileConfiguration menuConfig = getMenuConfig();
        String title = ColorUtils.translate(
                menuConfig.getString("menu-title", "<#f5b841><b>Actions:</b> <white>%player_name%</white>")
                        .replace("%player_name%", target.getName()));
        int size = menuConfig.getInt("size", 27);

        // The target travels inside the menu, so a click never has to read a name back from the
        // title (and never has to be looked up in a map that could go stale).
        StaffMenuHolder holder = StaffMenuHolder.menu(StaffMenuHolder.Kind.PLAYER_ACTIONS).target(target);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.attach(inv);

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

        staff.openInventory(inv);
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (StaffMenuHolder.of(event.getInventory()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player staff)) return;

        StaffMenuHolder menu = StaffMenuHolder.of(event.getInventory());
        if (menu == null || menu.kind() != StaffMenuHolder.Kind.PLAYER_ACTIONS) return;

        // Always cancelled: no item can be taken out of the menu.
        event.setCancelled(true);

        ItemStack clicked = event.getCurrentItem();
        if (clicked == null || !clicked.hasItemMeta()) return;

        Player target = menu.target();
        if (target == null || !target.isOnline()) {
            staff.sendMessage(plugin.getConfigManager().getMessage("menu-actions.target-offline"));
            staff.closeInventory();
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
        }
        // Teleport action
        else if (slot == menuConfig.getInt("items.teleport.slot", 12)) {
            staff.closeInventory();
            staff.teleport(target.getLocation());
            staff.sendMessage(plugin.getConfigManager().getMessage("freeze.staff-notify-teleport")
                    .replace("%player_name%", target.getName()));
        }
        // View Inventory action
        else if (slot == menuConfig.getInt("items.inventory.slot", 14)) {
            staff.closeInventory();
            staff.openInventory(target.getInventory());
        }
        // Kill action
        else if (slot == menuConfig.getInt("items.kill.slot", 16)) {
            staff.closeInventory();
            target.setHealth(0.0);
            staff.sendMessage(plugin.getConfigManager().getMessage("menu-actions.kill-success")
                    .replace("%craftersstaff_target%", target.getName()));
        }
        // Ban action
        else if (slot == menuConfig.getInt("items.ban.slot", 22)) {
            staff.closeInventory();
            executeBan(staff, target);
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
