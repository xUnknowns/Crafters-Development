package com.craftersstaff.plugin.managers;

import com.craftersstaff.api.events.StaffModeChangeEvent;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.VersionUtils;
import com.google.inject.Inject;
import com.google.inject.Singleton;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;

@Singleton
public class StaffManager {

    private final CraftersStaffPlugin plugin;
    // Thread-safe collections (migrated from HashSet/HashMap)
    private final Set<UUID> staffMode;
    private final Set<UUID> vanished;
    // Map of FrozenPlayer -> StaffWhoFroze (UUID)
    private final Map<UUID, UUID> frozen;
    private final Map<UUID, Integer> freezeTasks = new ConcurrentHashMap<>();
    private final Map<UUID, Integer> freezeAlertCounts = new ConcurrentHashMap<>();
    private final Set<UUID> staffChat;
    private final Map<UUID, UUID> watching;
    private final Map<UUID, Long> staffModeStartTime;
    // Map of Staff -> FrozenPlayer (Active Chat Session)
    private final Map<UUID, UUID> staffChatTargets = new ConcurrentHashMap<>();
    
    // Items definition – keyed by item id (compass, freeze, vanish, etc.)
    private final java.util.Map<String, ItemStack> staffItems = new java.util.LinkedHashMap<>();
    private final java.util.Map<String, Integer> itemSlots = new java.util.LinkedHashMap<>();

    @Inject
    public StaffManager(CraftersStaffPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.staffMode = ConcurrentHashMap.newKeySet();
        this.vanished = ConcurrentHashMap.newKeySet();
        this.frozen = new ConcurrentHashMap<>();
        this.staffChat = ConcurrentHashMap.newKeySet();
        this.watching = new ConcurrentHashMap<>();
        this.staffModeStartTime = new ConcurrentHashMap<>();
        initItems(configManager);
    }

    private void initItems(ConfigManager configManager) {
        staffItems.clear();
        itemSlots.clear();

        org.bukkit.configuration.file.FileConfiguration itemsCfg = configManager.getConfig("items");

        // Default slots as fallback if items.yml not present
        java.util.Map<String, Integer> defaultSlots = new java.util.LinkedHashMap<>();
        defaultSlots.put("compass",      8);
        defaultSlots.put("freeze",       1);
        defaultSlots.put("vanish",       4);
        defaultSlots.put("inspector",    5);
        defaultSlots.put("random-tp",    0);
        defaultSlots.put("enderchest",   3);
        defaultSlots.put("nightvision",  7);

        java.util.Map<String, String> defaultMaterials = new java.util.LinkedHashMap<>();
        defaultMaterials.put("compass",     "COMPASS");
        defaultMaterials.put("freeze",      "BLAZE_ROD");
        defaultMaterials.put("vanish",      "ENDER_EYE");
        defaultMaterials.put("inspector",   "CHEST");
        defaultMaterials.put("random-tp",   "ENDER_PEARL");
        defaultMaterials.put("enderchest",  "ENDER_CHEST");
        defaultMaterials.put("nightvision", "POTION");

        for (String id : defaultSlots.keySet()) {
            String cfgPath = "items." + id;
            boolean enabled = itemsCfg.getBoolean(cfgPath + ".enabled", true);
            if (!enabled) continue;

            int slot = itemsCfg.getInt(cfgPath + ".slot", defaultSlots.get(id));
            String matName = itemsCfg.getString(cfgPath + ".material", defaultMaterials.get(id));
            String name = itemsCfg.getString(cfgPath + ".name", "<white>" + id);
            java.util.List<String> lore = itemsCfg.getStringList(cfgPath + ".lore");

            Material mat = VersionUtils.getMaterial(matName, matName);
            ItemStack item = createItem(mat, name, lore, id);

            staffItems.put(id, item);
            itemSlots.put(id, slot);
        }
    }

    private ItemStack createItem(Material material, String name, java.util.List<String> lore) {
        return createItem(material, name, lore, null);
    }

    private ItemStack createItem(Material material, String name, java.util.List<String> lore, String itemId) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(ColorUtils.translate(name));
            java.util.List<String> coloredLore = new ArrayList<>();
            if (lore != null) {
                for (String line : lore) {
                    coloredLore.add(ColorUtils.translate(line));
                }
            }
            meta.setLore(coloredLore);

            // NBT tag: mark as staff item
            org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "staff_item");
            meta.getPersistentDataContainer().set(key, org.bukkit.persistence.PersistentDataType.BYTE, (byte) 1);

            // NBT tag: store item id for identification
            if (itemId != null) {
                org.bukkit.NamespacedKey idKey = new org.bukkit.NamespacedKey(plugin, "staff_item_id");
                meta.getPersistentDataContainer().set(idKey, org.bukkit.persistence.PersistentDataType.STRING, itemId);
            }

            item.setItemMeta(meta);
        }
        return item;
    }
    
    public void reload() {
        initItems(plugin.getConfigManager());
    }

    public boolean isInStaffMode(Player player) {
        return staffMode.contains(player.getUniqueId());
    }

    public boolean isStaffItem(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return false;
        org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "staff_item");
        return item.getItemMeta().getPersistentDataContainer().has(key, org.bukkit.persistence.PersistentDataType.BYTE);
    }

    public String getStaffItemId(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return null;
        org.bukkit.NamespacedKey idKey = new org.bukkit.NamespacedKey(plugin, "staff_item_id");
        return item.getItemMeta().getPersistentDataContainer().getOrDefault(idKey, org.bukkit.persistence.PersistentDataType.STRING, null);
    }

    public void enableStaffMode(Player player) {
        if (isInStaffMode(player)) {
            return;
        }

        StaffModeChangeEvent event = new StaffModeChangeEvent(player, true);
        org.bukkit.Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;
        
        saveInventory(player);
        
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        
        giveStaffItems(player);
        
        staffMode.add(player.getUniqueId());
        
        if (plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.auto-spectator", false)) {
            player.setGameMode(GameMode.SPECTATOR);
        } else {
            player.setGameMode(GameMode.CREATIVE);
            player.setAllowFlight(true);
        }
        
        if (!isVanished(player)) {
            setVanished(player, true, true);
        }
        
        if (plugin.getConfigManager().getConfig("config").getBoolean("features.staff-mode.auto-nightvision", true)) {
            player.addPotionEffect(new org.bukkit.potion.PotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, false, false));
        }
        
        player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.enabled"));
        VersionUtils.sendActionBar(player, "§aStaff Mode: ON");
        plugin.syncStaffState(player);
    }

    public void disableStaffMode(Player player) {
        if (!isInStaffMode(player)) return;

        com.craftersstaff.api.events.StaffModeChangeEvent event = new com.craftersstaff.api.events.StaffModeChangeEvent(player, false);
        org.bukkit.Bukkit.getPluginManager().callEvent(event);
        if (event.isCancelled()) return;
        
        boolean wasVanished = isVanished(player);
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        boolean persistVanish = config.getBoolean("features.vanish.persist-on-staff-disable", true);
        boolean autoEnableVanish = config.getBoolean("features.vanish.auto-enable-on-staff-disable", false);
        
        player.getInventory().clear();
        restoreInventory(player);
        
        staffMode.remove(player.getUniqueId());
        
        if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
            player.setAllowFlight(false);
            player.setFlying(false);
        }
        
        // Handle vanish persistence
        if (wasVanished) {
            if (!persistVanish) {
                // Remove vanish if persist is disabled
                setVanished(player, false, true);
            }
            // If persist is enabled, keep vanish active
        } else {
            // If was not vanished but auto-enable is on
            if (autoEnableVanish) {
                setVanished(player, true, true);
            }
        }
        
        player.removePotionEffect(org.bukkit.potion.PotionEffectType.NIGHT_VISION);
        
        player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.disabled"));
        plugin.syncStaffState(player);
    }
    
    public void giveStaffItems(Player player) {
        for (java.util.Map.Entry<String, ItemStack> entry : staffItems.entrySet()) {
            int slot = itemSlots.getOrDefault(entry.getKey(), 0);
            player.getInventory().setItem(slot, entry.getValue());
        }
    }

    public void setStaffMode(Player player, boolean enabled) {
        // Internal usage for loading from DB without logic, or direct toggle
        if (enabled) staffMode.add(player.getUniqueId());
        else staffMode.remove(player.getUniqueId());
    }

    public boolean isStaffChat(Player player) {
        return staffChat.contains(player.getUniqueId());
    }

    public void setStaffChat(Player player, boolean enabled) {
        if (enabled) {
            staffChat.add(player.getUniqueId());
            player.sendMessage(plugin.getConfigManager().getMessage("staff-chat.enabled"));
        } else {
            staffChat.remove(player.getUniqueId());
            player.sendMessage(plugin.getConfigManager().getMessage("staff-chat.disabled"));
        }
    }

    public void toggleStaffChat(Player player) {
        setStaffChat(player, !isStaffChat(player));
    }

    public void sendStaffChatMessage(Player player, String message) {
        String format = plugin.getConfigManager().getMessage("staff-chat.format");
        String rankPrefix = plugin.getDependencyManager().getPrefix(player);
        
        String finalMessage = format
            .replace("%player_name%", player.getName())
            .replace("%craftersstaff_rank_prefix%", rankPrefix)
            .replace("%craftersstaff_prefix%", plugin.getConfigManager().getConfig("config").getString("settings.prefix", ""))
            .replace("%craftersstaff_message%", message);
            
        finalMessage = finalMessage.replace("&", "§");

        plugin.broadcastStaffMessage("craftersstaff.chat", finalMessage, true);
        if (plugin.getStaffNetworkMessageListener() != null) {
            plugin.getStaffNetworkMessageListener().sendStaffChat(player, message);
        }
    }

    public void relayStaffChat(String playerName, String message, String originServer) {
        String format = plugin.getConfigManager().getMessage("staff-chat.format");
        String finalMessage = format
                .replace("%player_name%", playerName)
                .replace("%craftersstaff_rank_prefix%", "")
                .replace("%craftersstaff_prefix%", plugin.getConfigManager().getConfig("config").getString("settings.prefix", ""))
                .replace("%craftersstaff_message%", message)
                .replace("&", "§");

        if (originServer != null && !originServer.isEmpty()) {
            finalMessage = "[" + originServer + "] " + finalMessage;
        }

        plugin.broadcastStaffMessage("craftersstaff.chat", finalMessage, true);
    }

    public boolean isVanished(Player player) {
        return vanished.contains(player.getUniqueId());
    }

    public void setVanished(Player player, boolean enabled) {
        setVanished(player, enabled, false);
    }

    public void setVanished(Player player, boolean enabled, boolean silent) {
        com.craftersstaff.api.events.StaffVanishEvent event = new com.craftersstaff.api.events.StaffVanishEvent(player, enabled);
        org.bukkit.Bukkit.getPluginManager().callEvent(event);

        if (enabled) {
            vanished.add(player.getUniqueId());
            boolean total = player.hasPermission("craftersstaff.vanish.total");
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                if (total || !p.hasPermission("craftersstaff.vanish.view")) {
                    p.hidePlayer(plugin, player);
                }
            }
            if (!silent) {
                player.sendMessage(plugin.getConfigManager().getMessage("vanish.enabled"));
            }
        } else {
            vanished.remove(player.getUniqueId());
            for (Player p : plugin.getServer().getOnlinePlayers()) {
                p.showPlayer(plugin, player);
            }
            if (!silent) {
                player.sendMessage(plugin.getConfigManager().getMessage("vanish.disabled"));
            }
        }
        plugin.syncStaffState(player);
    }

    public boolean isFrozen(Player player) {
        return frozen.containsKey(player.getUniqueId());
    }

    public UUID getFreezer(Player player) {
        return frozen.get(player.getUniqueId());
    }

    public void setFrozen(Player player, boolean enabled) {
        setFrozen(player, enabled, null);
    }

    public void setFrozen(Player player, boolean enabled, String staffName) {
        Player staff = staffName != null ? org.bukkit.Bukkit.getPlayer(staffName) : null;
        if (enabled) {
            com.craftersstaff.api.events.PlayerFreezeEvent event = new com.craftersstaff.api.events.PlayerFreezeEvent(player, staff);
            org.bukkit.Bukkit.getPluginManager().callEvent(event);

            UUID staffUUID = null;
            if (staff != null) {
                staffUUID = staff.getUniqueId();
                // Set Staff Chat Target
                staffChatTargets.put(staffUUID, player.getUniqueId());
                staff.sendMessage(plugin.getConfigManager().getMessage("freeze-chat.entered")
                    .replace("%craftersstaff_target%", player.getName()));
            }
            frozen.put(player.getUniqueId(), staffUUID);
            
            // Disable fly
            if (player.getGameMode() != GameMode.CREATIVE && player.getGameMode() != GameMode.SPECTATOR) {
                if (player.isFlying()) {
                    player.setFlying(false);
                }
                player.setAllowFlight(false);
            }
            
            // Send initial freeze message immediately
            java.util.List<String> frozenMsg = plugin.getConfigManager().getMessageList("freeze.target-frozen");
            for (String line : frozenMsg) {
                player.sendMessage(ColorUtils.translate(line));
            }
            
            // Start recurring message task (every 10 seconds)
            startFreezeTask(player, staffName);
        } else {
            com.craftersstaff.api.events.PlayerUnfreezeEvent event = new com.craftersstaff.api.events.PlayerUnfreezeEvent(player, staff);
            org.bukkit.Bukkit.getPluginManager().callEvent(event);

            frozen.remove(player.getUniqueId());
            stopFreezeTask(player);
            String staffMsgName = staffName != null ? staffName : "Staff";
            player.sendMessage(plugin.getConfigManager().getMessage("freeze.target-unfrozen")
                    .replace("%craftersstaff_staff%", staffMsgName));
        }
        plugin.syncStaffState(player);
    }

    private void startFreezeTask(Player player, String staffName) {
        stopFreezeTask(player); // Cancel existing if any
        
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        boolean alertsEnabled = config.getBoolean("features.freeze.repetitive-alerts.enabled", true);
        if (!alertsEnabled) return;
        
        int intervalSeconds = config.getInt("features.freeze.repetitive-alerts.interval", 10);
        int maxCount = config.getInt("features.freeze.repetitive-alerts.max-count", 0);
        long ticks = intervalSeconds * 20L;
        
        freezeAlertCounts.put(player.getUniqueId(), 0);
        
        int taskId = org.bukkit.Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
            if (!player.isOnline() || !isFrozen(player)) {
                stopFreezeTask(player);
                return;
            }
            
            int count = freezeAlertCounts.getOrDefault(player.getUniqueId(), 0);
            if (maxCount > 0 && count >= maxCount) {
                stopFreezeTask(player);
                return;
            }
            
            // Send periodic alert
            java.util.List<String> periodicMsg = plugin.getConfigManager().getMessageList("freeze.periodic-alert");
            if (periodicMsg != null && !periodicMsg.isEmpty()) {
                for (String line : periodicMsg) {
                    player.sendMessage(ColorUtils.translate(line));
                }
            } else {
                // Fallback to original
                java.util.List<String> frozenMsg = plugin.getConfigManager().getMessageList("freeze.target-frozen");
                for (String line : frozenMsg) {
                    player.sendMessage(ColorUtils.translate(line));
                }
            }
            
            freezeAlertCounts.put(player.getUniqueId(), count + 1);
            
        }, ticks, ticks);
        
        freezeTasks.put(player.getUniqueId(), taskId);
    }

    private void stopFreezeTask(Player player) {
        if (freezeTasks.containsKey(player.getUniqueId())) {
            org.bukkit.Bukkit.getScheduler().cancelTask(freezeTasks.get(player.getUniqueId()));
            freezeTasks.remove(player.getUniqueId());
        }
        freezeAlertCounts.remove(player.getUniqueId());
    }

    public Set<UUID> getStaffMode() {
        return staffMode;
    }
    
    public UUID getStaffChatTarget(Player staff) {
        return staffChatTargets.get(staff.getUniqueId());
    }
    
    public void removeStaffChatTarget(Player staff) {
        staffChatTargets.remove(staff.getUniqueId());
    }
    
    public void removeStaffChatTargetForTarget(UUID target) {
        staffChatTargets.entrySet().removeIf(entry -> {
            if (entry.getValue().equals(target)) {
                Player staff = org.bukkit.Bukkit.getPlayer(entry.getKey());
                if (staff != null) {
                    staff.sendMessage(plugin.getConfigManager().getMessage("freeze-chat.target-left"));
                }
                return true;
            }
            return false;
        });
    }

    public Set<UUID> getVanished() {
        return vanished;
    }

    public Set<UUID> getFrozen() {
        return frozen.keySet();
    }

    public void removeFrozenPlayer(Player player) {
        frozen.remove(player.getUniqueId());
        stopFreezeTask(player);
    }

    public void loadPlayer(UUID uuid) {
        plugin.getDatabaseManager().loadPlayerData(uuid.toString(), this);
    }

    /**
     * Libera TODAS las referencias en memoria de un jugador al desconectarse.
     * Esto previene fugas de memoria (Memory Leaks) en sesiones largas del servidor.
     * IMPORTANTE: los estados de staffMode y vanished se limpian solo si el jugador
     *             ya fue guardado en DB. El guardado se hace en PlayerListener.onQuit ANTES
     *             de llamar a este método.
     */
    public void cleanup(UUID uuid) {
        // Limpiar estado de Staff Mode y Vanish (ya persistidos en DB antes de llegar aqui)
        staffMode.remove(uuid);
        vanished.remove(uuid);
        staffChat.remove(uuid);
        staffModeStartTime.remove(uuid);
        staffChatTargets.remove(uuid);
        // Limpiar al objetivo del chat si este staff es quien monitorea
        staffChatTargets.values().removeIf(target -> target.equals(uuid));

        // Cancelar y limpiar la tarea de freeze si existe
        Integer freezeTask = freezeTasks.remove(uuid);
        if (freezeTask != null) {
            org.bukkit.Bukkit.getScheduler().cancelTask(freezeTask);
        }

        // Limpiar freeze: si el jugador era staff, quitar freeze de su víctima
        frozen.remove(uuid);
        // Si el jugador era la víctima de alguien, quitarlo del mapa
        frozen.values().removeIf(staffWhoFroze -> staffWhoFroze.equals(uuid));

        // Limpiar sesiones de watching
        watching.remove(uuid);
        watching.values().removeIf(target -> target.equals(uuid));
    }

    public void restoreStaffMode(Player player) {
        restoreStaffMode(player, true);
    }

    public void restoreStaffMode(Player player, boolean silent) {
        if (!isInStaffMode(player)) return;
        
        // Don't save inventory as it should be safe in file
        // Just apply effects
        player.getInventory().clear();
        player.getInventory().setArmorContents(null);
        
        giveStaffItems(player);
        
        player.setGameMode(GameMode.CREATIVE);
        player.setAllowFlight(true);
        
        if (isVanished(player)) {
            refreshVanish(player, silent);
        }
        
        if (!silent) {
            player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.enabled"));
        }
    }

    public void applyRemoteStaffState(Player player, boolean remoteStaffMode, boolean remoteVanish, boolean remoteFreeze, String sourceServer) {
        UUID uuid = player.getUniqueId();

        if (remoteStaffMode) {
            staffMode.add(uuid);
            staffModeStartTime.putIfAbsent(uuid, System.currentTimeMillis());
            restoreStaffMode(player, true);
        } else {
            if (isInStaffMode(player)) {
                disableStaffMode(player);
            } else {
                staffMode.remove(uuid);
            }
            staffModeStartTime.remove(uuid);
        }

        if (remoteVanish) {
            vanished.add(uuid);
            refreshVanish(player, true);
        } else if (isVanished(player)) {
            setVanished(player, false, true);
        } else {
            vanished.remove(uuid);
        }

        if (remoteFreeze) {
            frozen.putIfAbsent(uuid, null);
        } else {
            frozen.remove(uuid);
            stopFreezeTask(player);
        }

        plugin.getDatabaseManager().savePlayerDataAsync(uuid.toString(), remoteStaffMode, remoteVanish, remoteFreeze, sourceServer);
    }
    
    public void refreshVanish(Player player) {
        refreshVanish(player, true);
    }

    public void refreshVanish(Player player, boolean silent) {
        if (!isVanished(player)) return;
        
        boolean total = player.hasPermission("craftersstaff.vanish.total");
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (total || !p.hasPermission("craftersstaff.vanish.view")) {
                p.hidePlayer(plugin, player);
            }
        }
        if (!silent) {
            player.sendMessage(plugin.getConfigManager().getMessage("vanish.enabled"));
        }
    }

    public String getStaffModeDuration(Player player) {
        if (!staffModeStartTime.containsKey(player.getUniqueId())) return "0s";
        long startTime = staffModeStartTime.get(player.getUniqueId());
        long durationMillis = System.currentTimeMillis() - startTime;
        long seconds = durationMillis / 1000;
        long minutes = seconds / 60;
        long hours = minutes / 60;
        
        if (hours > 0) return String.format("%dh %dm %ds", hours, minutes % 60, seconds % 60);
        if (minutes > 0) return String.format("%dm %ds", minutes, seconds % 60);
        return seconds + "s";
    }

    public void savePlayer(UUID uuid) {
        plugin.getDatabaseManager().savePlayerData(
            uuid.toString(),
            staffMode.contains(uuid),
            vanished.contains(uuid),
            frozen.containsKey(uuid)
        );
    }

    public void savePlayerAsync(UUID uuid) {
        plugin.getDatabaseManager().savePlayerDataAsync(
            uuid.toString(),
            staffMode.contains(uuid),
            vanished.contains(uuid),
            frozen.containsKey(uuid)
        );
    }

    public void saveAll() {
        // Save all online players data
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            savePlayer(player.getUniqueId());
        }
    }
    
    private void saveInventory(Player player) {
        File userFile = new File(plugin.getDataFolder(), "userdata/" + player.getUniqueId() + ".yml");
        if (!userFile.getParentFile().exists()) userFile.getParentFile().mkdirs();
        
        FileConfiguration config = YamlConfiguration.loadConfiguration(userFile);
        config.set("inventory", player.getInventory().getContents());
        config.set("armor", player.getInventory().getArmorContents());
        config.set("gamemode", player.getGameMode().name());
        
        try {
            config.save(userFile);
            // player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.inventory-saved"));
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
    
    private void restoreInventory(Player player) {
        File userFile = new File(plugin.getDataFolder(), "userdata/" + player.getUniqueId() + ".yml");
        if (!userFile.exists()) {
             player.setGameMode(GameMode.SURVIVAL);
             return;
        }
        
        FileConfiguration config = YamlConfiguration.loadConfiguration(userFile);
        
        List<?> inventoryList = config.getList("inventory");
        if (inventoryList != null) {
            ItemStack[] contents = inventoryList.toArray(new ItemStack[0]);
            player.getInventory().setContents(contents);
        }
        
        List<?> armorList = config.getList("armor");
        if (armorList != null) {
            ItemStack[] armor = armorList.toArray(new ItemStack[0]);
            player.getInventory().setArmorContents(armor);
        }
        
        String gamemodeName = config.getString("gamemode");
        if (gamemodeName != null) {
            try {
                player.setGameMode(GameMode.valueOf(gamemodeName));
            } catch (IllegalArgumentException e) {
                player.setGameMode(GameMode.SURVIVAL);
            }
        } else {
            player.setGameMode(GameMode.SURVIVAL);
        }
        
        // player.sendMessage(plugin.getConfigManager().getMessage("staff-mode.inventory-restored"));
    }
}
