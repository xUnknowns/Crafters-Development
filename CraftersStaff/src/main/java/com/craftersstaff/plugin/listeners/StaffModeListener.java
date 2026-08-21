package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

public class StaffModeListener implements Listener {

    private final CraftersStaffPlugin plugin;
    private final Random random = new Random();
    private final java.util.Map<java.util.UUID, java.lang.Long> suppressUntil = new java.util.HashMap<>();

    public StaffModeListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        if (!plugin.getStaffManager().isInStaffMode(event.getPlayer())) return;
        java.util.UUID id = event.getPlayer().getUniqueId();
        java.lang.Long until = suppressUntil.get(id);
        if (until != null && until > System.currentTimeMillis()) {
            event.setCancelled(true);
            return;
        }
        if (!(event.getRightClicked() instanceof Player)) return;
        
        // Fix double interaction
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) return;
        
        Player player = event.getPlayer();
        Player target = (Player) event.getRightClicked();
        ItemStack item = player.getInventory().getItemInMainHand();
        
        if (item == null || !item.hasItemMeta()) return;
        
        // Freeze
        if ("freeze".equals(plugin.getStaffManager().getStaffItemId(item))) {
            event.setCancelled(true);
            boolean frozen = !plugin.getStaffManager().isFrozen(target);
            if (frozen) {
                plugin.getStaffManager().setFrozen(target, true, player.getName());
                player.sendMessage(plugin.getConfigManager().getMessage("freeze.frozen").replace("%craftersstaff_target%", target.getName()));
            } else {
                plugin.getStaffManager().setFrozen(target, false);
                player.sendMessage(plugin.getConfigManager().getMessage("freeze.unfrozen").replace("%craftersstaff_target%", target.getName()));
            }
        }
        // Inspector
        else if ("inspector".equals(plugin.getStaffManager().getStaffItemId(item))) {
            event.setCancelled(true);
            player.openInventory(target.getInventory());
        }
        // Ender Chest
        else if ("enderchest".equals(plugin.getStaffManager().getStaffItemId(item))) {
            event.setCancelled(true);
            player.openInventory(target.getEnderChest());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (!plugin.getStaffManager().isInStaffMode(event.getPlayer())) return;
        java.util.UUID id = event.getPlayer().getUniqueId();
        java.lang.Long until = suppressUntil.get(id);
        if (until != null && until > System.currentTimeMillis()) {
            event.setCancelled(true);
            return;
        }
        
        Player player = event.getPlayer();
        ItemStack item = event.getItem();
        Action action = event.getAction();
        
        // Handle Item Interactions
        if (item != null && item.hasItemMeta()) {
            // Vanish
            if ("vanish".equals(plugin.getStaffManager().getStaffItemId(item))) {
                if (action.name().contains("RIGHT") || action.name().contains("LEFT")) {
                    event.setCancelled(true);
                    plugin.getStaffManager().setVanished(player, !plugin.getStaffManager().isVanished(player));
                }
            }
            // Night Vision
            else if ("nightvision".equals(plugin.getStaffManager().getStaffItemId(item))) {
                if (action.name().contains("RIGHT") || action.name().contains("LEFT")) {
                    event.setCancelled(true);
                    if (player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
                        player.removePotionEffect(PotionEffectType.NIGHT_VISION);
                        player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.nightvision-disabled"));
                    } else {
                        player.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, false, false));
                        player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.nightvision-enabled"));
                    }
                }
            }
            // Random TP
            else if ("random-tp".equals(plugin.getStaffManager().getStaffItemId(item))) {
                if (action.name().contains("RIGHT")) {
                    event.setCancelled(true);
                    if (Bukkit.getOnlinePlayers().size() < 5) {
                        player.sendMessage(plugin.getConfigManager().getMessage("random-teleport.no-players") + " (Min 5)");
                        return;
                    }
                    List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
                    players.remove(player);
                    if (players.isEmpty()) return;
                    
                    Player target = players.get(random.nextInt(players.size()));
                    player.teleport(target);
                    player.sendMessage(plugin.getConfigManager().getMessage("random-teleport.success").replace("%craftersstaff_target%", target.getName()));
                }
            }
            // Compass
            else if ("compass".equals(plugin.getStaffManager().getStaffItemId(item))) {
                event.setCancelled(true);
                if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
                    try {
                        player.teleport(player.getLocation().add(player.getLocation().getDirection().multiply(3)));
                    } catch (Exception e) {}
                } else if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
                    Block block = player.getTargetBlock(null, 100);
                    if (block != null && block.getType() != Material.AIR) {
                        player.teleport(block.getLocation().add(0, 1, 0));
                    }
                }
            }
        }
        
        // Silent chest opening
        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null) {
            Block block = event.getClickedBlock();
            if (block.getState() instanceof Container) {
                if (plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.silent-chest-opening")) {
                    event.setCancelled(true);
                    Container container = (Container) block.getState();
                    // Open inventory without sound/animation ideally, but simpler here:
                    player.openInventory(container.getInventory());
                    player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.silent-chest"));
                } else if (!plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.can-open-chests")) {
                    event.setCancelled(true);
                    player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.cannot-open-chests"));
                }
            }
        }
        
        // Prevent physical interactions (pressure plates, crops)
        if (action == Action.PHYSICAL) {
             event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        if (!plugin.getStaffManager().isInStaffMode(event.getPlayer())) return;
        
        if (plugin.getConfigManager().getConfig("config").getBoolean("features.command-whitelist.enabled", true)) {
            String message = event.getMessage();
            String command = message.split(" ")[0].toLowerCase();
            
            List<String> allowed = plugin.getConfigManager().getConfig("config").getStringList("features.command-whitelist.allowed-commands");
            
            boolean isAllowed = false;
            // Check if command starts with any allowed command (simple check)
            // Or exact match (safer)
            for (String s : allowed) {
                if (command.equals(s) || command.startsWith(s + " ")) {
                    isAllowed = true;
                    break;
                }
            }
            
            // Allow essential commands by default if not in list
            if (command.equals("/staff") || command.equals("/craftersstaff") || command.equals("/mod")) isAllowed = true;

            if (!isAllowed && !event.getPlayer().hasPermission("craftersstaff.bypass.whitelist")) {
                event.setCancelled(true);
                event.getPlayer().sendMessage(plugin.getConfigManager().getMessage("staff-mode.command-blocked"));
            }
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (plugin.getStaffManager().isInStaffMode(event.getPlayer())) {
            if (!plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.can-break-blocks")) {
                event.setCancelled(true);
                // event.getPlayer().sendMessage(plugin.getConfigManager().getMessage("staff-mode.cannot-break"));
            }
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (plugin.getStaffManager().isInStaffMode(event.getPlayer())) {
            if (!plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.can-break-blocks")) {
                event.setCancelled(true);
                // event.getPlayer().sendMessage(plugin.getConfigManager().getMessage("staff-mode.cannot-place"));
            }
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player) {
            Player player = (Player) event.getDamager();
            if (plugin.getStaffManager().isInStaffMode(player)) {
                if (!plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.can-damage-entities")) {
                    event.setCancelled(true);
                    // player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.cannot-damage"));
                }
            }
        }
    }

    @EventHandler
    public void onDropItem(PlayerDropItemEvent event) {
        if (plugin.getStaffManager().isInStaffMode(event.getPlayer())) {
            ItemStack item = event.getItemDrop().getItemStack();
            if (plugin.getStaffManager().isStaffItem(item)) {
                event.setCancelled(true);
                suppressUntil.put(event.getPlayer().getUniqueId(), System.currentTimeMillis() + 300);
            }
        }
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();

        // Prevent moving staff items in own inventory
        if (plugin.getStaffManager().isInStaffMode(player)) {
            ItemStack current = event.getCurrentItem();
            ItemStack cursor = event.getCursor();
            
            if ((current != null && plugin.getStaffManager().isStaffItem(current)) || 
                (cursor != null && plugin.getStaffManager().isStaffItem(cursor))) {
                event.setCancelled(true);
                String msg = plugin.getConfigManager().getMessage("staff-mode.cannot-move-items");
                if (msg != null && !msg.isEmpty()) {
                    player.sendMessage(msg);
                }
                player.updateInventory();
                return;
            }
        }
        
        // Prevent taking items from a staff member's inventory (if viewed by others)
        if (event.getClickedInventory() != null && event.getClickedInventory().getHolder() instanceof Player) {
            Player holder = (Player) event.getClickedInventory().getHolder();
            if (plugin.getStaffManager().isInStaffMode(holder) && !holder.equals(player)) {
                 ItemStack item = event.getCurrentItem();
                 if (item != null && plugin.getStaffManager().isStaffItem(item)) {
                     event.setCancelled(true);
                     player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.item-protected"));
                 }
            }
        }
    }
    
    @EventHandler
    public void onPickupItem(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player) {
            Player player = (Player) event.getEntity();
            if (plugin.getStaffManager().isInStaffMode(player)) {
                if (plugin.getStaffManager().isVanished(player)) {
                    event.setCancelled(true);
                }
            }
        }
    }

    private boolean isItem(ItemStack item, ItemStack target) {
        if (item == null || target == null) return false;
        if (item.getType() != target.getType()) return false;
        if (!item.hasItemMeta() || !target.hasItemMeta()) return false;
        return item.getItemMeta().getDisplayName().equals(target.getItemMeta().getDisplayName());
    }
}
