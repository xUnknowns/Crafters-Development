package dev.xunknown.crafterslogin.managers;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.PlayerLocation;
import dev.xunknown.crafterslogin.models.SpawnType;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

@Singleton
public class SpawnManager {
    private final CraftersLogin plugin;
    private final File locationsFile;
    private YamlConfiguration locations;
    
    // Memory cache of the locations
    private final Map<SpawnType, PlayerLocation> spawns = new HashMap<>();
    
    // Original locations & Inventories
    private final Map<UUID, PlayerLocation> savedLocations = new HashMap<>();
    private final Map<UUID, ItemStack[]> savedInventories = new HashMap<>();
    private final Map<UUID, ItemStack[]> savedArmor = new HashMap<>();
    private final java.util.Set<UUID> isolatedPlayers = new java.util.HashSet<>();

    @Inject
    public SpawnManager(CraftersLogin plugin) {
        this.plugin = plugin;
        this.locationsFile = new File(plugin.getDataFolder(), "spawns.yml");
        loadLocations();
    }

    private void loadLocations() {
        if (!locationsFile.exists()) {
            locationsFile.getParentFile().mkdirs();
            try {
                locationsFile.createNewFile();
            } catch (IOException e) {
                plugin.getLogger().log(Level.SEVERE, "Could not create locations.yml", e);
            }
        }
        locations = YamlConfiguration.loadConfiguration(locationsFile);
        
        for (SpawnType type : SpawnType.values()) {
            String path = type.name().toLowerCase() + "-spawn";
            if (locations.contains(path)) {
                spawns.put(type, new PlayerLocation(
                    locations.getString(path + ".world"),
                    locations.getDouble(path + ".x"),
                    locations.getDouble(path + ".y"),
                    locations.getDouble(path + ".z"),
                    (float) locations.getDouble(path + ".yaw"),
                    (float) locations.getDouble(path + ".pitch")
                ));
            }
        }
    }

    private void saveLocations() {
        try {
            locations.save(locationsFile);
        } catch (IOException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not save locations.yml", e);
        }
    }

    public void setSpawn(SpawnType type, Location location) {
        PlayerLocation loc = PlayerLocation.fromBukkit(location);
        spawns.put(type, loc);
        
        String path = type.name().toLowerCase() + "-spawn";
        locations.set(path + ".world", loc.getWorld());
        locations.set(path + ".x", loc.getX());
        locations.set(path + ".y", loc.getY());
        locations.set(path + ".z", loc.getZ());
        locations.set(path + ".yaw", loc.getYaw());
        locations.set(path + ".pitch", loc.getPitch());
        saveLocations();
    }
    
    public void unsetSpawn(SpawnType type) {
        spawns.remove(type);
        String path = type.name().toLowerCase() + "-spawn";
        locations.set(path, null);
        saveLocations();
    }

    public Location getSpawn(SpawnType type) {
        PlayerLocation loc = spawns.get(type);
        if (loc == null) return null;
        
        World world = Bukkit.getWorld(loc.getWorld());
        if (world == null && plugin.getConfig().getBoolean("spawns.use-multiverse-core", true) && isMultiverseLoaded()) {
            // Attempt to load world via Multiverse if not loaded
            plugin.getLogger().info("[Multiverse] Attempting to load world: " + loc.getWorld());
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "mv load " + loc.getWorld());
            world = Bukkit.getWorld(loc.getWorld());
        }
        
        if (world == null) return null;
        return new Location(world, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch());
    }

    public void teleportToSpawn(Player player, SpawnType type) {
        Location spawn = getSpawn(type);
        if (spawn != null) {
            player.teleport(spawn);
        }
    }
    
    public boolean hasSpawn(SpawnType type) {
        return spawns.containsKey(type);
    }
    
    // === Isolation (Inventories & Original Location) ===
    
    public void isolatePlayer(Player player) {
        // Save Location
        savedLocations.put(player.getUniqueId(), PlayerLocation.fromBukkit(player.getLocation()));
        
        // Save & Clear Inventory if configured
        if (plugin.getConfig().getBoolean("spawns.isolate-inventories-until-login", true)) {
            savedInventories.put(player.getUniqueId(), player.getInventory().getContents());
            savedArmor.put(player.getUniqueId(), player.getInventory().getArmorContents());
            
            player.getInventory().clear();
            player.getInventory().setArmorContents(null);
            player.updateInventory();
        }

        // Track as isolated
        isolatedPlayers.add(player.getUniqueId());

        // Hide the player from everyone (if enabled in config)
        if (plugin.getConfig().getBoolean("spawns.hide-players-while-unauthenticated", true)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!p.equals(player)) {
                    p.hidePlayer(plugin, player);
                }
            }
        }
    }
    
    /**
     * Restores inventory and visibility only.
     * Call teleportToSpawn() after this when a configured spawn should handle the location.
     */
    public void restoreInventoryAndVisibility(Player player) {
        // Discard saved location — the spawn config will determine where to go
        savedLocations.remove(player.getUniqueId());

        // Remove from isolated set
        isolatedPlayers.remove(player.getUniqueId());

        // Restore Inventory
        if (savedInventories.containsKey(player.getUniqueId())) {
            player.getInventory().setContents(savedInventories.remove(player.getUniqueId()));
            player.getInventory().setArmorContents(savedArmor.remove(player.getUniqueId()));
            player.updateInventory();
        }

        // Show the player to everyone
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.equals(player)) {
                p.showPlayer(plugin, player);
            }
        }
    }

    /**
     * Full restore: teleports to original saved location, restores inventory and visibility.
     * Used when no configured spawn point should override the location.
     */
    public void restorePlayer(Player player) {
        // Restore Location to where they were before isolation
        PlayerLocation loc = savedLocations.remove(player.getUniqueId());
        if (loc != null) {
            World world = Bukkit.getWorld(loc.getWorld());
            if (world != null) {
                player.teleport(new Location(world, loc.getX(), loc.getY(), loc.getZ(), loc.getYaw(), loc.getPitch()));
            }
        }

        // Remove from isolated set
        isolatedPlayers.remove(player.getUniqueId());

        // Restore Inventory
        if (savedInventories.containsKey(player.getUniqueId())) {
            player.getInventory().setContents(savedInventories.remove(player.getUniqueId()));
            player.getInventory().setArmorContents(savedArmor.remove(player.getUniqueId()));
            player.updateInventory();
        }

        // Show the player to everyone
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.equals(player)) {
                p.showPlayer(plugin, player);
            }
        }
    }

    public boolean isIsolated(Player player) {
        return isolatedPlayers.contains(player.getUniqueId());
    }

    private boolean isMultiverseLoaded() {
        return Bukkit.getPluginManager().isPluginEnabled("Multiverse-Core");
    }
}
