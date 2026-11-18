package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.StaffMenuBuilder;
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
        if (!(event.getWhoClicked() instanceof Player)) return;
        String title = event.getView().getTitle();
        
        String rawTitle = org.bukkit.ChatColor.stripColor(title);
        String prefix = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("config").getString("settings.prefix", "&8[&6CraftersStaff&8]")));
        
        String staffListTitle = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("menus/staff_list").getString("menu-title", "&6&lStaff Online")));
        if (staffListTitle.startsWith(prefix)) staffListTitle = staffListTitle.replace(prefix, "").trim();
        staffListTitle = staffListTitle.replace("[CraftersStaff]", "").trim();
        
        String playerListTitle = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("menus/player_list").getString("menu-title", "&6&lOnline Players")));
        if (playerListTitle.startsWith(prefix)) playerListTitle = playerListTitle.replace(prefix, "").trim();
        playerListTitle = playerListTitle.replace("[CraftersStaff]", "").trim();
        
        String detailTitleFormat = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("menus/staff_detail").getString("menu-title", "&6&lDetails of %player%")));
        String[] detailParts = detailTitleFormat.split("%player_name%");
        String detailPrefix = detailParts[0];
        if (detailPrefix.startsWith(prefix)) detailPrefix = detailPrefix.replace(prefix, "").trim();
        detailPrefix = detailPrefix.replace("[CraftersStaff]", "").trim();
        
        if (rawTitle.equals(playerListTitle) || rawTitle.equals(staffListTitle) || rawTitle.startsWith(detailPrefix)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        String title = event.getView().getTitle();

        String rawTitle = org.bukkit.ChatColor.stripColor(title);
        String prefix = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("config").getString("settings.prefix", "&8[&6CraftersStaff&8]")));
        
        // Clean Staff List Title
        String staffListTitle = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("menus/staff_list").getString("menu-title", "&6&lStaff Online")));
        if (staffListTitle.startsWith(prefix)) staffListTitle = staffListTitle.replace(prefix, "").trim();
        staffListTitle = staffListTitle.replace("[CraftersStaff]", "").trim();

        // Clean Player List Title (use same source as builder)
        String playerListTitle = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("menus/player_list").getString("menu-title", "&6&lOnline Players")));
        if (playerListTitle.startsWith(prefix)) playerListTitle = playerListTitle.replace(prefix, "").trim();
        playerListTitle = playerListTitle.replace("[CraftersStaff]", "").trim();
        
        // Clean Detail Title Format logic (use same source as builder)
        String detailTitleFormat = org.bukkit.ChatColor.stripColor(com.craftersstaff.plugin.utils.ColorUtils.translate(plugin.getConfigManager().getConfig("menus/staff_detail").getString("menu-title", "&6&lDetails of %player%")));
        String[] detailParts = detailTitleFormat.split("%player_name%");
        String detailPrefix = detailParts[0];
        if (detailPrefix.startsWith(prefix)) detailPrefix = detailPrefix.replace(prefix, "").trim();
        detailPrefix = detailPrefix.replace("[CraftersStaff]", "").trim();
        
        if (rawTitle.equals(playerListTitle)) {
            event.setCancelled(true);
            handlePlayerListClick(event, player);
        } else if (rawTitle.equals(staffListTitle)) {
            event.setCancelled(true);
            handleStaffListClick(event, player);
        } else if (rawTitle.startsWith(detailPrefix)) {
             event.setCancelled(true);
             handleStaffDetailClick(event, player);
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
    
    private void handleStaffDetailClick(InventoryClickEvent event, Player player) {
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
        
        String title = event.getView().getTitle();
        String prefixConfig = com.craftersstaff.plugin.utils.ColorUtils.translate(
                plugin.getConfigManager().getConfig("config").getString("settings.prefix", "&8[&6CraftersStaff&8]"));

        String format = plugin.getConfigManager().getConfig("menus/staff_detail").getString("menu-title", "&6&lDetails of %player%");
        String[] parts = format.split("%player_name%");
        String prefix = com.craftersstaff.plugin.utils.ColorUtils.translate(parts[0]);
        
        if (prefix.startsWith(prefixConfig)) prefix = prefix.replace(prefixConfig, "").trim();
        prefix = prefix.replace("[CraftersStaff]", "").trim();

        String targetName = title.substring(prefix.length()).trim();
        if (parts.length > 1) {
             String suffix = com.craftersstaff.plugin.utils.ColorUtils.translate(parts[1]);
             if (targetName.endsWith(suffix)) {
                 targetName = targetName.substring(0, targetName.length() - suffix.length()).trim();
             }
        }
        
        Player target = Bukkit.getPlayer(targetName);
        if (target == null) {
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
            com.craftersstaff.plugin.managers.PlayerActionsMenuManager menuManager = 
                new com.craftersstaff.plugin.managers.PlayerActionsMenuManager(plugin);
            menuManager.openMenu(player, target);
        }
    }

    private String getLegacyOwner(SkullMeta meta) {
        return meta.getOwner();
    }
}
