package dev.xunknown.crafterslogin.gui;

import com.comphenix.protocol.PacketType;
import com.comphenix.protocol.ProtocolLibrary;
import com.comphenix.protocol.ProtocolManager;
import com.comphenix.protocol.events.ListenerPriority;
import com.comphenix.protocol.events.PacketAdapter;
import com.comphenix.protocol.events.PacketEvent;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.UUIDUtils;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SignLoginManager — Manages the Sign-based GUI for authentication using ProtocolLib.
 */
public class SignLoginManager {

    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;
    private final ProtocolManager protocolManager;

    // Track which players are currently in a Sign GUI interaction
    // Value: true if registering, false if logging in
    private final Map<UUID, Boolean> activeSignModes = new ConcurrentHashMap<>();
    
    // Cache for the first PIN during registration
    private final Map<UUID, String> firstPinCache = new ConcurrentHashMap<>();
    
    // Store the fake sign location so we can restore the original block later
    private final Map<UUID, Location> signLocations = new ConcurrentHashMap<>();

    public SignLoginManager(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();

        ProtocolManager pm = null;
        if (plugin.getServer().getPluginManager().isPluginEnabled("ProtocolLib")) {
            try {
                pm = ProtocolLibrary.getProtocolManager();
                registerPacketListener(pm);
                plugin.getLogger().info("[SignLogin] ProtocolLib detected — Sign GUI enabled.");
            } catch (Exception e) {
                plugin.getLogger().warning("[SignLogin] Failed to hook ProtocolLib: " + e.getMessage() + ". Sign GUI disabled.");
            }
        } else {
            plugin.getLogger().info("[SignLogin] ProtocolLib not found — Sign GUI disabled. Install ProtocolLib to enable it.");
        }
        this.protocolManager = pm;
    }

    // =========================================================================
    // Public API
    // =========================================================================

    public void openLoginSign(Player player) {
        if (protocolManager == null) {
            plugin.getLogger().warning("[SignLogin] Cannot open Sign GUI: ProtocolLib not installed.");
            return;
        }
        UUID uuid = player.getUniqueId();
        activeSignModes.put(uuid, false);
        
        String[] text = new String[] {
            "",
            "^^^^^^^^^^^^^^^",
            "Type your Password",
            ""
        };
        
        sendSignAndOpen(player, text);
    }

    public void openRegisterSign(Player player) {
        if (protocolManager == null) {
            plugin.getLogger().warning("[SignLogin] Cannot open Sign GUI: ProtocolLib not installed.");
            return;
        }
        UUID uuid = player.getUniqueId();
        activeSignModes.put(uuid, true);
        firstPinCache.remove(uuid);
        
        String[] text = new String[] {
            "",
            "^^^^^^^^^^^^^^^",
            "Type new Password",
            ""
        };
        
        sendSignAndOpen(player, text);
    }
    
    public void cleanup(UUID uuid) {
        activeSignModes.remove(uuid);
        firstPinCache.remove(uuid);
        restoreSignBlock(uuid);
    }
    
    public void restoreSignBlock(UUID uuid) {
        Location loc = signLocations.remove(uuid);
        Player player = Bukkit.getPlayer(uuid);
        if (loc != null && player != null && player.isOnline()) {
            // Restore the original block to the client
            player.sendBlockChange(loc, loc.getBlock().getBlockData());
        }
    }

    // =========================================================================
    // Internal Logic
    // =========================================================================

    private void sendSignAndOpen(Player player, String[] text) {
        UUID uuid = player.getUniqueId();
        
        // Pick a location for the fake sign (usually just slightly below the player to avoid visual glitches)
        Location loc = player.getLocation().clone().add(0, 2, 0);
        
        // Ensure y is within world bounds
        if (loc.getBlockY() > loc.getWorld().getMaxHeight() - 2) {
            loc.setY(loc.getWorld().getMaxHeight() - 2);
        }
        
        signLocations.put(uuid, loc);
        
        Material signMat = Material.getMaterial("OAK_WALL_SIGN");
        if (signMat == null) signMat = Material.getMaterial("WALL_SIGN");
        
        // Send a fake Sign block
        player.sendBlockChange(loc, signMat.createBlockData());
        
        // Send the text to the sign
        player.sendSignChange(loc, text);
        
        // Delay opening the sign slightly to ensure the client has processed the block change
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (player.isOnline() && activeSignModes.containsKey(uuid)) {
                try {
                    // Open the sign editor via ProtocolLib
                    com.comphenix.protocol.events.PacketContainer openSign = protocolManager.createPacket(PacketType.Play.Server.OPEN_SIGN_EDITOR);
                    openSign.getBlockPositionModifier().write(0, new com.comphenix.protocol.wrappers.BlockPosition(loc.getBlockX(), loc.getBlockY(), loc.getBlockZ()));
                    protocolManager.sendServerPacket(player, openSign);
                } catch (Exception e) {
                    plugin.getLogger().warning("Failed to open sign GUI for " + player.getName());
                }
            }
        }, 3L);
    }

    private void registerPacketListener(ProtocolManager pm) {
        pm.addPacketListener(new PacketAdapter(plugin, ListenerPriority.NORMAL, PacketType.Play.Client.UPDATE_SIGN) {
            @Override
            public void onPacketReceiving(PacketEvent event) {
                Player player = event.getPlayer();
                UUID uuid = player.getUniqueId();
                
                if (!activeSignModes.containsKey(uuid)) {
                    return; // Not in our sign GUI
                }
                
                // Cancel the packet so the server doesn't actually try to update a real sign
                event.setCancelled(true);
                
                // Get the text from the sign (line 0)
                String[] lines = event.getPacket().getStringArrays().read(0);
                String input = lines[0]; // The player types on the first line
                
                if (input == null) input = "";
                input = input.trim();
                
                final String finalInput = input;
                final boolean isReg = activeSignModes.get(uuid);
                
                Bukkit.getScheduler().runTask(plugin, () -> {
                    // Restore the block
                    restoreSignBlock(uuid);
                    
                    if (finalInput.isEmpty()) {
                        player.sendMessage(messages.getMessage("gui.pin-too-short").replace("%min%", "1"));
                        return;
                    }
                    
                    if (isReg) {
                        handleRegistrationConfirm(player, finalInput);
                    } else {
                        handleLoginConfirm(player, finalInput);
                    }
                });
            }
        });
    }

    private void handleLoginConfirm(Player player, String password) {
        UUID uuid = player.getUniqueId();
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());
                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessage("login.not-registered")));
                    return;
                }

                PlayerAccount account = accountOpt.get();
                boolean matches = dev.xunknown.crafterslogin.utils.PasswordUtils.verifyPassword(password, account.getPassword());

                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (matches) {
                        String ip = player.getAddress() != null
                            ? player.getAddress().getAddress().getHostAddress() : "unknown";
                        plugin.getSessionManager().createSession(uuid, ip);
                        plugin.setAuthenticated(uuid, true);
                        plugin.getSpawnManager().restoreInventoryAndVisibility(player);
                        if (plugin.getSpawnManager().hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                            plugin.getSpawnManager().teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                        }
                        activeSignModes.remove(uuid);
                        player.sendMessage(messages.getMessageNoPrefix("login.success", "player", player.getName()));
                        if (plugin.getSentinelBridge() != null) {
                            plugin.getSentinelBridge().emitAuthUpdate(player, true);
                        }
                        Bukkit.getPluginManager().callEvent(
                            new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, false));
                    } else {
                        player.sendMessage(messages.getMessage("gui.incorrect-pin"));
                        // Re-open
                        openLoginSign(player);
                    }
                });
            } catch (SQLException e) {
                Bukkit.getScheduler().runTask(plugin, () ->
                    player.sendMessage(messages.getMessage("admin.error")));
            }
        });
    }

    private void handleRegistrationConfirm(Player player, String password) {
        UUID uuid = player.getUniqueId();
        String cachedFirst = firstPinCache.get(uuid);

        if (cachedFirst == null) {
            // First pass
            dev.xunknown.crafterslogin.utils.PasswordValidator validator = new dev.xunknown.crafterslogin.utils.PasswordValidator(plugin);
            String errorKey = validator.validatePassword(player, password);
            if (errorKey != null) {
                String msg = messages.getMessageNoPrefix(errorKey);
                if (errorKey.equals("security.password-too-short")) {
                    int minLen = plugin.getConfig().getInt("security.password-complexity.min-length", 8);
                    msg = msg.replace("%crafterslogin_min_length%", String.valueOf(minLen));
                }
                player.sendMessage(msg);
                openRegisterSign(player); // Re-open
                return;
            }

            firstPinCache.put(uuid, password);
            player.sendMessage(messages.getMessage("gui.first-pin-good"));
            
            // Open confirmation sign
            activeSignModes.put(uuid, true);
            String[] text = new String[] {
                "",
                "^^^^^^^^^^^^^^^",
                "Confirm Password",
                ""
            };
            sendSignAndOpen(player, text);
            
        } else {
            // Second pass
            if (!cachedFirst.equals(password)) {
                firstPinCache.remove(uuid);
                player.sendMessage(messages.getMessage("gui.pin-mismatch"));
                openRegisterSign(player);
                return;
            }

            // Matches — register
            String ip = player.getAddress() != null
                ? player.getAddress().getAddress().getHostAddress() : "unknown";

            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    String hash = dev.xunknown.crafterslogin.utils.PasswordUtils.hashPassword(password, "BCRYPT", 12);

                    PlayerAccount account = new PlayerAccount();
                    account.setUsername(player.getName());
                    account.setUsernameLower(player.getName().toLowerCase());
                    account.setOfflineUuid(UUIDUtils.generateOfflineUUID(player.getName()));
                    account.setPassword(hash);
                    account.setLastIp(ip);
                    account.setRegistrationIp(ip);
                    account.setLastSeen(System.currentTimeMillis());
                    account.setRegistrationDate(System.currentTimeMillis());
                    
                    database.createAccount(account);

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        plugin.getSessionManager().createSession(uuid, ip);
                        plugin.setAuthenticated(uuid, true);
                        plugin.getSpawnManager().restoreInventoryAndVisibility(player);
                        
                        if (plugin.getSpawnManager().hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.FIRST_JOIN)) {
                            plugin.getSpawnManager().teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.FIRST_JOIN);
                        } else if (plugin.getSpawnManager().hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                            plugin.getSpawnManager().teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                        }
                        
                        activeSignModes.remove(uuid);
                        firstPinCache.remove(uuid);
                        
                        player.sendMessage(messages.getMessageNoPrefix("register.success", "player", player.getName()));
                        if (plugin.getSentinelBridge() != null) {
                            plugin.getSentinelBridge().emitAuthUpdate(player, true);
                        }
                        Bukkit.getPluginManager().callEvent(
                            new dev.xunknown.crafterslogin.api.events.PlayerRegisterEvent(player));
                        Bukkit.getPluginManager().callEvent(
                            new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, false));
                    });
                } catch (SQLException e) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessage("admin.error")));
                }
            });
        }
    }
}
