package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.StaffMenuBuilder;
import com.craftersstaff.plugin.utils.StaffMenuHolder;
import com.craftersstaff.plugin.utils.VersionUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
@SuppressWarnings("deprecation")

public class StaffMenuListener implements Listener {

    private final CraftersStaffPlugin plugin;
    private final StaffMenuBuilder menuBuilder;

    public StaffMenuListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.menuBuilder = new StaffMenuBuilder(plugin);
    }
    
    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        // The menu carries its holder, so the drag is cancelled whoever opened it and whatever the
        // title says. Reading the title here is what used to throw once an admin made the format
        // just the placeholder.
        if (StaffMenuHolder.of(event.getInventory()) != null) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) return;

        StaffMenuHolder menu = StaffMenuHolder.of(event.getInventory());
        if (menu == null) return;

        event.setCancelled(true);

        switch (menu.kind()) {
            case PLAYER_LIST -> handlePlayerListClick(event, player);
            case STAFF_LIST -> handleStaffListClick(event, player);
            case STAFF_DETAIL -> handleStaffDetailClick(event, player, menu.target());
            default -> { }
        }
    }

    private void handleStaffListClick(InventoryClickEvent event, Player player) {
        ItemStack item = event.getCurrentItem();
        if (item == null) return;
        
        // Back Button by slot or name/material (supports basehead)
        int backSlot = plugin.getConfigManager().getConfig("menus/staff_list").getInt("items.back-button.slot", 49);
        if (event.getSlot() == backSlot) {
            player.closeInventory();
            return;
        }
        
        // Head Click -> Open Detail Menu
        Material headMat = VersionUtils.getMaterial("PLAYER_HEAD", "SKULL_ITEM");
        if (item.getType() == headMat) {
            SkullMeta meta = (SkullMeta) item.getItemMeta();
            if (meta == null) return;
            
            String playerName = null;
            if (!VersionUtils.isLegacy()) {
                 org.bukkit.OfflinePlayer op = meta.getOwningPlayer();
                 if (op != null) playerName = op.getName();
            } else {
                 playerName = getLegacyOwner(meta);
            }
            
            if (playerName == null) {
                playerName = org.bukkit.ChatColor.stripColor(meta.getDisplayName());
            }
            
            Player target = Bukkit.getPlayer(playerName);
            if (target != null) {
                player.openInventory(menuBuilder.createStaffDetailMenu(target));
            } else {
                player.sendMessage(plugin.getConfigManager().getMessage("general.player-not-found"));
            }
        }
    }
    
    private void handleStaffDetailClick(InventoryClickEvent event, Player player, Player targetFromMenu) {
        ItemStack item = event.getCurrentItem();
        if (item == null) return;
        
        org.bukkit.configuration.file.FileConfiguration cfg = plugin.getConfigManager().getConfig("menus/staff_detail");
        int freezeSlot = cfg.getInt("items.actions.freeze.slot", 11);
        int tpSlot = cfg.getInt("items.actions.teleport.slot", 13);
        int invSlot = cfg.getInt("items.actions.inventory.slot", 15);
        int backSlot = cfg.getInt("items.back-button.slot", 22);

        org.bukkit.configuration.file.FileConfiguration mainCfg = plugin.getConfigManager().getConfig("config");
        java.util.List<java.util.Map<?, ?>> quickActions = mainCfg.getMapList("features.staff-inspect.quick-actions");
        java.util.Set<Integer> quickSlots = new java.util.HashSet<>();
        for (java.util.Map<?, ?> raw : quickActions) {
            if (raw == null) continue;
            Object slotObj = raw.get("slot");
            if (slotObj instanceof Number) {
                quickSlots.add(((Number) slotObj).intValue());
            }
        }

        int slot = event.getSlot();

        if (slot == backSlot) {
            player.openInventory(menuBuilder.createStaffListMenu());
            return;
        }

        if (slot != freezeSlot && slot != tpSlot && slot != invSlot && !quickSlots.contains(slot)) {
            return;
        }
        
        // The target travels inside the menu, so a renamed title can neither point to a different
        // player nor blow up while it is parsed.
        Player target = targetFromMenu;
        if (target == null || !target.isOnline()) {
            player.closeInventory();
            player.sendMessage(plugin.getConfigManager().getMessage("general.player-not-found"));
            return;
        }
        
        if (slot == freezeSlot && target.equals(player)) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.self-action-error"));
            return;
        }
        
        if (!player.hasPermission("craftersstaff.admin.actions")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return;
        }

        if (slot == freezeSlot) {
            player.performCommand("freeze " + target.getName());
            player.closeInventory();
        } else if (slot == tpSlot) {
            player.teleport(target);
            player.sendMessage(plugin.getConfigManager().getMessage("random-teleport.success").replace("%craftersstaff_target%", target.getName()));
            player.closeInventory();
        } else if (slot == invSlot) {
            player.openInventory(target.getInventory());
        } else if (quickSlots.contains(slot)) {
            java.util.Map<?, ?> selected = null;
            for (java.util.Map<?, ?> raw : quickActions) {
                if (raw == null) continue;
                Object slotObj = raw.get("slot");
                if (slotObj instanceof Number && ((Number) slotObj).intValue() == slot) {
                    selected = raw;
                    break;
                }
            }
            if (selected != null) {
                Object cmdObj = selected.get("command");
                if (cmdObj != null) {
                    String cmd = String.valueOf(cmdObj).trim();
                    if (cmd.startsWith("/")) {
                        cmd = cmd.substring(1);
                    }
                    cmd = cmd.replace("%player_name%", target.getName());
                    player.performCommand(cmd);
                    player.closeInventory();
                }
            }
        }
    }

    private void handlePlayerListClick(InventoryClickEvent event, Player player) {
        ItemStack item = event.getCurrentItem();
        if (item == null) return;

        // Back Button for player list by slot
        int backSlot = plugin.getConfigManager().getConfig("menus/player_list").getInt("items.back-button.slot", 49);
        if (event.getSlot() == backSlot) {
            player.closeInventory();
            return;
        }

        Material headMat = VersionUtils.getMaterial("PLAYER_HEAD", "SKULL_ITEM");
        if (item.getType() == headMat) {
            SkullMeta meta = (SkullMeta) item.getItemMeta();
            if (meta == null) return;
            
            String playerName = null;
            if (!VersionUtils.isLegacy()) {
                 org.bukkit.OfflinePlayer op = meta.getOwningPlayer();
                 if (op != null) playerName = op.getName();
            } else {
                 playerName = getLegacyOwner(meta);
            }
            
            if (playerName == null) playerName = org.bukkit.ChatColor.stripColor(meta.getDisplayName());
            
            Player target = Bukkit.getPlayer(playerName);
            if (target == null) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.player-not-found"));
                return;
            }
            
            if (target.equals(player)) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.self-action-error"));
                return;
            }

            // Any click opens the player actions menu
            if (!player.hasPermission("craftersstaff.players.actions")) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                return;
            }
            
            // Open player actions menu
            plugin.getPlayerActionsMenuManager().openMenu(player, target);
        }
    }

    private String getLegacyOwner(SkullMeta meta) {
        return meta.getOwner();
    }
}
