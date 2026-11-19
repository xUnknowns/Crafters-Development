package com.craftersstaff.plugin.utils;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.configuration.file.FileConfiguration;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.StaffManager;

import java.util.*;
@SuppressWarnings("deprecation")

public class StaffMenuBuilder {

    private final CraftersStaffPlugin plugin;
    private final StaffManager staffManager;

    public StaffMenuBuilder(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.staffManager = plugin.getStaffManager();
    }

    public Inventory createPlayerListMenu() {
        FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/player_list");
        String title = ColorUtils.translate(menuConfig.getString("menu-title", "&6&lOnline Players"));
        int size = menuConfig.getInt("size", 54);
        
        StaffMenuHolder holder = StaffMenuHolder.menu(StaffMenuHolder.Kind.PLAYER_LIST);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.attach(inv);

        // The frame comes from items.yml; whatever it paints is skipped by the head layout, so a
        // custom border never hides a player.
        Set<Integer> reserved = new HashSet<>();
        reserved.addAll(paintFiller(inv, menuConfig, size, "GRAY_STAINED_GLASS_PANE"));
        reserved.addAll(paintHeader(inv, menuConfig, size, Bukkit.getOnlinePlayers().size()));
        reserved.add(menuConfig.getInt("items.back-button.slot", 53));

        List<Integer> validSlots = innerSlots(menuConfig, size, reserved);
        int slotIndex = 0;
        
        String staffLabel = ColorUtils.translate(menuConfig.getString("labels.status.staff", "&c[Staff] "));
        String offDutyLabel = ColorUtils.translate(menuConfig.getString("labels.status.off-duty", "&e[Off duty] "));
        String vanishLabel = ColorUtils.translate(menuConfig.getString("labels.status.vanish", "&5[Vanish] "));
        String freezeLabel = ColorUtils.translate(menuConfig.getString("labels.status.freeze", "&b[Freeze] "));
        String normalLabel = ColorUtils.translate(menuConfig.getString("labels.status.normal", "&aNormal"));

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (slotIndex >= validSlots.size()) break;
            
            ItemStack skull = VersionUtils.getPlayerHead(online);
            SkullMeta meta = (SkullMeta) skull.getItemMeta();
            VersionUtils.setSkullSkin(meta, online);
            
            String nameFormat = ColorUtils.translate(menuConfig.getString("items.player-head.name", "&a%player%"));
            meta.setDisplayName(nameFormat.replace("%player_name%", online.getName()));
            
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.player-head.lore")) {
                String status = normalLabel;
                if (staffManager.isFrozen(online)) status = freezeLabel;
                else if (staffManager.isVanished(online)) status = vanishLabel;
                else if (online.hasPermission("craftersstaff.use")) {
                    // Two different situations used to read as one: a staff member on duty and one
                    // merely holding the permission both printed "ON DUTY".
                    status = staffManager.isInStaffMode(online) ? staffLabel : offDutyLabel;
                }

                line = line.replace("%craftersstaff_rank%", getRank(online))
                           .replace("%craftersstaff_money%", getMoney(online))
                           .replace("%craftersstaff_world%", online.getWorld().getName())
                           .replace("%craftersstaff_ping%", String.valueOf(getPing(online)))
                           .replace("%craftersstaff_status%", status);
                lore.add(ColorUtils.translate(line));
            }
            
            meta.setLore(lore);
            skull.setItemMeta(meta);
            
            inv.setItem(validSlots.get(slotIndex++), skull);
        }

        if (menuConfig.contains("items.back-button")) {
            String materialName = menuConfig.getString("items.back-button.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.back-button.name", "&cBack"));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.back-button.lore")) {
                lore.add(ColorUtils.translate(line));
            }
            int slot = menuConfig.getInt("items.back-button.slot", 53);
            inv.setItem(slot, createItem(VersionUtils.getMaterial(materialName, "ARROW"), name, lore));
        }
        
        return inv;
    }

    private String getRank(Player player) {
        String rank = plugin.getDependencyManager().getRank(player.getName());
        return (rank == null || rank.isEmpty()) ? "Unknown" : rank;
    }

    private String getMoney(Player player) {
        if (plugin.getDependencyManager().hasVault()) {
            return String.valueOf((int) plugin.getDependencyManager().getBalance(player.getName()));
        }
        return "0";
    }

    private int getPing(Player player) {
        try {
            return player.getPing();
        } catch (NoSuchMethodError e) {
            return 0; // Legacy support
        }
    }

    /**
     * Paints the frame declared in {@code items.filler} and returns the slots it used.
     *
     * <p>A border is decoration, never a fixed layout: every menu file owns its own pane material,
     * name and slot list, which is what makes a menu fully customisable without touching code.</p>
     */
    private Set<Integer> paintFiller(Inventory inv, FileConfiguration menuConfig, int size, String defaultMaterial) {
        Set<Integer> used = new HashSet<>();
        if (!menuConfig.contains("items.filler")) {
            return used;
        }

        String materialName = menuConfig.getString("items.filler.material", defaultMaterial);
        String displayName = menuConfig.getString("items.filler.name", " ");
        Material material = VersionUtils.getMaterial(materialName, "STAINED_GLASS_PANE");
        ItemStack filler = new ItemStack(material);
        if (VersionUtils.isLegacy() && materialName.contains("GLASS_PANE")) {
            VersionUtils.setDurability(filler, (short) 7);
        }

        ItemMeta meta = filler.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtils.translate(displayName));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.filler.lore")) {
                lore.add(ColorUtils.translate(line));
            }
            if (!lore.isEmpty()) {
                meta.setLore(lore);
            }
            filler.setItemMeta(meta);
        }

        for (int slot : menuConfig.getIntegerList("items.filler.slots")) {
            if (slot >= 0 && slot < size) {
                inv.setItem(slot, filler);
                used.add(slot);
            }
        }
        return used;
    }

    /**
     * Paints the optional header strip: the item that names the menu and its live count.
     *
     * <p>{@code %craftersstaff_total%} is the only placeholder it fills, so the line reads as a
     * summary rather than as decoration an admin has to update by hand.</p>
     */
    private Set<Integer> paintHeader(Inventory inv, FileConfiguration menuConfig, int size, int count) {
        Set<Integer> used = new HashSet<>();
        if (!menuConfig.contains("items.header")) {
            return used;
        }

        int slot = menuConfig.getInt("items.header.slot", 4);
        if (slot < 0 || slot >= size) {
            return used;
        }

        Material material = VersionUtils.getMaterial(
                menuConfig.getString("items.header.material", "BOOK"), "BOOK");
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtils.translate(fillHeader(
                    menuConfig.getString("items.header.name", "&6&lOnline"), count)));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.header.lore")) {
                lore.add(ColorUtils.translate(fillHeader(line, count)));
            }
            if (!lore.isEmpty()) {
                meta.setLore(lore);
            }
            item.setItemMeta(meta);
        }

        inv.setItem(slot, item);
        used.add(slot);
        return used;
    }

    private String fillHeader(String line, int count) {
        return line.replace("%craftersstaff_total%", String.valueOf(count));
    }

    /**
     * Content slots of an inventory, in reading order.
     *
     * <p>{@code content-slots} in the file wins, so a custom layout never needs a code change.
     * Without it the rows between the top and bottom frames are used: slots already painted by
     * the frame, the header or a button are skipped, so a head never overwrites them however the
     * file is laid out.</p>
     */
    private List<Integer> innerSlots(FileConfiguration menuConfig, int size, Set<Integer> reserved) {
        List<Integer> slots = new ArrayList<>();

        List<Integer> configured = menuConfig.getIntegerList("content-slots");
        if (!configured.isEmpty()) {
            for (int slot : configured) {
                if (slot >= 0 && slot < size && !reserved.contains(slot)) {
                    slots.add(slot);
                }
            }
            return slots;
        }

        int rows = size / 9;
        if (size >= 27 && size % 9 == 0) {
            for (int row = 1; row < rows - 1; row++) {
                for (int col = 1; col <= 7; col++) {
                    int slot = row * 9 + col;
                    if (!reserved.contains(slot)) {
                        slots.add(slot);
                    }
                }
            }
        } else {
            for (int slot = 0; slot < size; slot++) {
                if (!reserved.contains(slot)) {
                    slots.add(slot);
                }
            }
        }
        return slots;
    }

    private int onlineStaffCount() {
        int count = 0;
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("craftersstaff.use")) {
                count++;
            }
        }
        return count;
    }
    
    public Inventory createStaffDetailMenu(Player target) {
        FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/staff_detail");
        String title = ColorUtils.translate(menuConfig.getString("menu-title", "&6&lDetails of %player_name%").replace("%player_name%", target.getName()));
        int size = menuConfig.getInt("size", 27);
        
        StaffMenuHolder holder = StaffMenuHolder.menu(StaffMenuHolder.Kind.STAFF_DETAIL).target(target);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.attach(inv);
        
        // Fill items from config (filler)
        paintFiller(inv, menuConfig, size, "BLUE_STAINED_GLASS_PANE");
        
        String active = menuConfig.getString("status-labels.active", "&a✔");
        String inactive = menuConfig.getString("status-labels.inactive", "&c✘");

        // Info Head
        if (menuConfig.contains("items.info-head")) {
            ItemStack skull = VersionUtils.getPlayerHead(target);
            SkullMeta meta = (SkullMeta) skull.getItemMeta();
            VersionUtils.setSkullSkin(meta, target);
            meta.setDisplayName(ColorUtils.translate(menuConfig.getString("items.info-head.name", "&eInformation")));
            
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.info-head.lore")) {
                String vanishStatus = staffManager.isVanished(target) ? active : inactive;
                String staffModeStatus = staffManager.isInStaffMode(target) ? active : inactive;
                
                line = line.replace("%player_name%", target.getName())
                           .replace("%craftersstaff_vanish_status%", vanishStatus)
                           .replace("%craftersstaff_staff_mode_status%", staffModeStatus)
                           .replace("%craftersstaff_world%", target.getWorld().getName());
                lore.add(ColorUtils.translate(line));
            }
            meta.setLore(lore);
            skull.setItemMeta(meta);
            inv.setItem(menuConfig.getInt("items.info-head.slot", 4), skull);
        }
        
        // Action Buttons (Freeze, Teleport, Inventory)
        if (menuConfig.contains("items.actions.freeze")) {
            String matName = menuConfig.getString("items.actions.freeze.material", "PACKED_ICE");
            String name = ColorUtils.translate(menuConfig.getString("items.actions.freeze.name", "&bFreeze / Unfreeze"));
            List<String> lore = new ArrayList<>();
            String status = staffManager.isFrozen(target) ? active : inactive;
            for (String line : menuConfig.getStringList("items.actions.freeze.lore")) {
                lore.add(ColorUtils.translate(line.replace("%craftersstaff_freeze_status%", status)));
            }
            inv.setItem(menuConfig.getInt("items.actions.freeze.slot", 11), createItem(VersionUtils.getMaterial(matName, "PACKED_ICE"), name, lore));
        }

        if (menuConfig.contains("items.actions.teleport")) {
            String matName = menuConfig.getString("items.actions.teleport.material", "ENDER_PEARL");
            String name = ColorUtils.translate(menuConfig.getString("items.actions.teleport.name", "&aTeleport"));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.actions.teleport.lore")) {
                lore.add(ColorUtils.translate(line.replace("%player_name%", target.getName())));
            }
            inv.setItem(menuConfig.getInt("items.actions.teleport.slot", 13), createItem(VersionUtils.getMaterial(matName, "ENDER_PEARL"), name, lore));
        }

        if (menuConfig.contains("items.actions.inventory")) {
            String matName = menuConfig.getString("items.actions.inventory.material", "CHEST");
            String name = ColorUtils.translate(menuConfig.getString("items.actions.inventory.name", "&6View Inventory"));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.actions.inventory.lore")) {
                lore.add(ColorUtils.translate(line.replace("%player_name%", target.getName())));
            }
            inv.setItem(menuConfig.getInt("items.actions.inventory.slot", 15), createItem(VersionUtils.getMaterial(matName, "CHEST"), name, lore));
        }

        org.bukkit.configuration.file.FileConfiguration mainConfig = plugin.getConfigManager().getConfig("config");
        java.util.List<java.util.Map<?, ?>> quickActions = mainConfig.getMapList("features.staff-inspect.quick-actions");
        for (java.util.Map<?, ?> raw : quickActions) {
            if (raw == null) continue;
            Object slotObj = raw.get("slot");
            Object materialObj = raw.get("material");
            Object nameObj = raw.get("name");
            Object loreObj = raw.get("lore");
            if (!(slotObj instanceof Number) || nameObj == null || materialObj == null) continue;
            int slot = ((Number) slotObj).intValue();
            if (slot < 0 || slot >= size) continue;
            String matName = String.valueOf(materialObj);
            String displayName = ColorUtils.translate(String.valueOf(nameObj));
            java.util.List<String> lore = new java.util.ArrayList<>();
            if (loreObj instanceof java.util.List) {
                for (Object lineObj : (java.util.List<?>) loreObj) {
                    if (lineObj != null) {
                        lore.add(ColorUtils.translate(String.valueOf(lineObj).replace("%player_name%", target.getName())));
                    }
                }
            }
            Material material = VersionUtils.getMaterial(matName, "PAPER");
            inv.setItem(slot, createItem(material, displayName, lore));
        }

        // Back Button
        if (menuConfig.contains("items.back-button")) {
            String matName = menuConfig.getString("items.back-button.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.back-button.name", "&cBack"));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.back-button.lore")) {
                lore.add(ColorUtils.translate(line));
            }
            int backSlot = menuConfig.getInt("items.back-button.slot", 22);
            inv.setItem(backSlot, createItem(VersionUtils.getMaterial(matName, "ARROW"), name, lore));
        }
        
        return inv;
    }
    
    // Helper for List<String> lore
    private ItemStack createItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore != null) {
            meta.setLore(lore);
        }
        item.setItemMeta(meta);
        return item;
    }

    public Inventory createStaffListMenu() {
        FileConfiguration config = plugin.getConfigManager().getConfig("menus/staff_list");
        String title = ColorUtils.translate(config.getString("menu-title", "&6&lStaff Online"));
        int size = config.getInt("size", 54);
        StaffMenuHolder holder = StaffMenuHolder.menu(StaffMenuHolder.Kind.STAFF_LIST);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.attach(inv);

        Set<Integer> reserved = new HashSet<>();
        reserved.addAll(paintFiller(inv, config, size, "GRAY_STAINED_GLASS_PANE"));
        reserved.addAll(paintHeader(inv, config, size, onlineStaffCount()));
        reserved.add(config.getInt("items.back-button.slot", 53));
        
        String enabled = ColorUtils.translate(config.getString("placeholders.enabled", "&a✔"));
        String disabled = ColorUtils.translate(config.getString("placeholders.disabled", "&c✘"));
        
        List<Integer> validSlots = innerSlots(config, size, reserved);
        int slotIndex = 0;
        
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (!online.hasPermission("craftersstaff.use")) continue;
            if (slotIndex >= validSlots.size()) break;
            
            ItemStack skull = VersionUtils.getPlayerHead(online);
            SkullMeta meta = (SkullMeta) skull.getItemMeta();
            VersionUtils.setSkullSkin(meta, online);
            
            String nameFormat = ColorUtils.translate(config.getString("items.player-head.name", "&a%player%"));
            meta.setDisplayName(nameFormat.replace("%player_name%", online.getName()));
            
            List<String> lore = new ArrayList<>();
            List<String> configLore = config.getStringList("items.player-head.lore");
            
            for (String line : configLore) {
                String rank = plugin.getDependencyManager().getRank(online.getName());
                // Strip prefix from rank if present
                String prefix = ColorUtils.translate(plugin.getConfigManager().getConfig("config")
                        .getString("settings.prefix", "&8[&6CraftersStaff&8]"));
                String strippedPrefix = prefix.replaceAll("(?i)§[0-9a-fk-or]", "");
                
                // Clean rank string
                rank = rank.replaceAll("(?i)§[0-9a-fk-or]", "");
                rank = rank.replace("[CraftersStaff]", "").trim();
                
                if (rank.startsWith(strippedPrefix)) {
                    rank = rank.substring(strippedPrefix.length()).trim();
                }

                String processedLine = ColorUtils.translate(line)
                    .replace("%craftersstaff_rank%", rank)
                    .replace("%craftersstaff_staff_mode%", staffManager.isInStaffMode(online) ? enabled : disabled)
                    .replace("%craftersstaff_vanish%", staffManager.isVanished(online) ? enabled : disabled);
                lore.add(processedLine);
            }
            
            meta.setLore(lore);
            skull.setItemMeta(meta);
            
            inv.setItem(validSlots.get(slotIndex++), skull);
        }

        String backName = ColorUtils.translate(config.getString("items.back-button.name", "&cBack"));
        List<String> backLore = new ArrayList<>();
        for (String line : config.getStringList("items.back-button.lore")) {
             backLore.add(ColorUtils.translate(line));
        }
        
        // Handle custom material/texture
        String matName = config.getString("items.back-button.material", "ARROW");
        String texture = config.getString("items.back-button.texture");
        ItemStack backItem;
        
        if (matName.equalsIgnoreCase("basehead") && texture != null && !texture.isEmpty()) {
            backItem = VersionUtils.createHead(texture);
            ItemMeta meta = backItem.getItemMeta();
            meta.setDisplayName(backName);
            meta.setLore(backLore);
            backItem.setItemMeta(meta);
        } else {
            Material backMat = VersionUtils.getMaterial(matName, "ARROW");
            backItem = createItem(backMat, backName, backLore.toArray(new String[0]));
        }
        
        int backSlot = config.getInt("items.back-button.slot", 53);
        inv.setItem(backSlot, backItem);
        
        return inv;
    }
    
    private ItemStack createItem(Material material, String name, String... lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        meta.setDisplayName(name);
        if (lore.length > 0) {
            meta.setLore(Arrays.asList(lore));
        }
        item.setItemMeta(meta);
        return item;
    }
}

