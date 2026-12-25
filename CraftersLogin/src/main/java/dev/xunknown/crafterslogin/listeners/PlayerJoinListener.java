package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.managers.SpawnManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.sql.SQLException;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.inject.Inject;

/**
 * PlayerJoinListener - Handles player joins with Velocity premium auto-login
 * Auto-login is triggered by plugin message from Velocity proxy
 */
public class PlayerJoinListener implements Listener {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;
    private final SessionManager sessionManager;
    private final SpawnManager spawnManager;
    // Tracks how many players are currently online per IP
    private final ConcurrentHashMap<String, AtomicInteger> concurrentPerIp = new ConcurrentHashMap<>();

    @Inject
    public PlayerJoinListener(CraftersLogin plugin) {
        this.plugin = plugin;
        // Injector automatically initializes plugin, we grab from plugin or ideally from injector directly,
        // but for now relying on plugin getters is a stepping stone. 
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();
        this.sessionManager = plugin.getSessionManager();
        this.spawnManager = plugin.getSpawnManager();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        if (plugin.getSentinelBridge() != null) {
            plugin.getSentinelBridge().recordPlayerJoin(player);
        }

        // Check bypass permission first
        if (player.hasPermission("crafterslogin.bypass")) {
            plugin.setAuthenticated(player.getUniqueId(), true);
            if (plugin.getSentinelBridge() != null) {
                plugin.getSentinelBridge().emitPlayerJoin(player);
            }
            return;
        }

        if (plugin.getSentinelBridge() != null) {
            plugin.getSentinelBridge().emitPlayerJoin(player);
        }

        String ip = player.getAddress().getAddress().getHostAddress();

        // Hide all isolated players from this newly joining player
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (plugin.getSpawnManager().isIsolated(online)) {
                player.hidePlayer(plugin, online);
            }
        }

        // Check max-concurrent-per-ip limit
        int maxConcurrent = plugin.getConfig().getInt("security.max-concurrent-per-ip", 0);
        if (maxConcurrent > 0) {
            AtomicInteger count = concurrentPerIp.computeIfAbsent(ip, k -> new AtomicInteger(0));
            if (count.get() >= maxConcurrent) {
                player.kickPlayer(messages.getMessage("restrictions.ip-max-connections",
                    "max", String.valueOf(maxConcurrent)));
                return;
            }
            count.incrementAndGet();
        }

        // Request session verification from Proxy (no-op in standalone mode)
        if (plugin.getConfig().getBoolean("network-sessions.remember-during-proxy-connection", true)) {
            plugin.getProxyMessagingManager().requestSessionVerify(player);
        }

        // Clear chat for player - send empty lines
        for (int i = 0; i < 50; i++) {
            player.sendMessage("");
        }

        // Save original location
        plugin.savePlayerOriginalLocation(player.getUniqueId(), player.getLocation());
        spawnManager.isolatePlayer(player);

        // Esperar un momento para que lleguen los mensajes de Velocity o ProtocolLib
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!player.isOnline()) return;

            // ---- Crafters Synergy: suspend StaffMode / Vanish during authentication ----
            // This runs on the main thread, satisfying the Synergy API threading requirement.
            dev.xunknown.crafterslogin.hooks.CraftersStaffSynergyHook synergy = plugin.getSynergyHook();
            if (synergy != null && synergy.isAvailable()) {
                boolean wasStaff   = synergy.isStaffModeActive(player);
                boolean wasVanish  = synergy.isVanishActive(player);

                if (wasStaff || wasVanish) {
                    plugin.getSynergyStateStore().store(player.getUniqueId(), wasStaff, wasVanish);
                    if (wasStaff)  synergy.disableStaffMode(player);
                    if (wasVanish) synergy.disableVanish(player);
                    plugin.getLogger().info("[Crafters Synergy] Temporarily suspended for " + player.getName()
                        + " [StaffMode=" + wasStaff + ", Vanish=" + wasVanish + "] during authentication.");
                }
            }
            // ---- End Synergy suspension ----

            // ---- Floodgate: Bedrock auto-login ----
            // Bedrock players (connected via Geyser + Floodgate) are already authenticated
            // by Xbox Live. We skip the password flow entirely for them.
            dev.xunknown.crafterslogin.hooks.FloodgateHook floodgate = plugin.getFloodgateHook();
            if (floodgate != null && floodgate.isAvailable() && floodgate.isBedrockPlayer(player)) {
                plugin.getLogger().info("[Floodgate] Bedrock auto-login for " + player.getName() + " (Xbox Live verified)");
                sessionManager.createSession(player.getUniqueId(), ip);
                plugin.setAuthenticated(player.getUniqueId(), true);

                // Register in DB if first time connecting
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        if (database.getAccountByUsername(player.getName()).isEmpty()) {
                            dev.xunknown.crafterslogin.models.PlayerAccount bedrockAccount =
                                new dev.xunknown.crafterslogin.models.PlayerAccount(
                                    player.getName(), player.getUniqueId(), "", null, true);
                            bedrockAccount.setLastIp(ip);
                            database.createAccount(bedrockAccount);
                            plugin.getLogger().info("[Floodgate] Registered new Bedrock account: " + player.getName());
                        }
                    } catch (Exception e) {
                        plugin.getLogger().warning("[Floodgate] DB error for Bedrock player " + player.getName() + ": " + e.getMessage());
                    }
                });

                Bukkit.getScheduler().runTask(plugin, () -> {
                    spawnManager.restoreInventoryAndVisibility(player);
                    if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                        spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                    }
                    player.sendMessage(messages.getMessageNoPrefix("premium.auto-login"));
                    if (plugin.getSentinelBridge() != null) {
                        plugin.getSentinelBridge().emitAuthUpdate(player, true);
                    }
                    Bukkit.getPluginManager().callEvent(
                        new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, true));
                });
                return;
            }
            // ---- End Floodgate block ----

            // Verificar autenticación premium por FastLogin (Standalone), UUID (Velocity) o por nombre (ProtocolLib fallback)
            boolean premiumByFastLogin = player.hasMetadata("fastlogin");
            boolean premiumByUuid = plugin.isPremiumAuthenticated(player.getUniqueId());
            boolean premiumByName = plugin.isPremiumAuthenticatedByName(player.getName());

            if (premiumByFastLogin || premiumByUuid || premiumByName) {
                String authSource = premiumByFastLogin ? " (FastLogin verified)" : (premiumByName ? " (ProtocolLib verified)" : " (Velocity)");
                plugin.getLogger().info("[Premium] Auto-login for " + player.getName() + authSource);
                sessionManager.createSession(player.getUniqueId(), ip);
                plugin.setAuthenticated(player.getUniqueId(), true);
                plugin.clearPremiumAuthenticationByName(player.getName());
                player.sendMessage(messages.getMessageNoPrefix("premium.auto-login"));
                if (plugin.getSentinelBridge() != null) {
                    plugin.getSentinelBridge().emitAuthUpdate(player, true);
                }
                // Fire success event so SynergyRestoreListener can restore StaffMode/Vanish
                Bukkit.getPluginManager().callEvent(
                    new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, true));
                return;
            }

            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                if (!player.isOnline()) return;
                try {
                    Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());
                    if (accountOpt.isPresent()) {
                        PlayerAccount account = accountOpt.get();
                        long now = System.currentTimeMillis();

                        // The ProtocolLib LoginPacketListener handles standalone premium verification via RSA handshake.
                        // We NO LONGER check if the offline UUID happens to match the mojang UUID,
                        // because that can be spoofed by cracked clients using the same name.

                        // Auto-login por IP: SOLO para cuentas NO premium con sesión guardada.
                        // Las cuentas premium NUNCA usan este fallback para evitar que cualquier
                        // persona desde la misma IP entre sin verificación real.
                        if (!account.isPremium() && account.isAutoLoginEnabled()
                                && account.getLastIp() != null
                                && account.getLastIp().equals(ip)
                                && now <= account.getAutoLoginUntil()) {
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                plugin.getLogger().info("[AutoLogin] IP auto-login for " + player.getName());
                                sessionManager.createSession(player.getUniqueId(), ip);
                                plugin.setAuthenticated(player.getUniqueId(), true);
                                plugin.getStaffSecurityManager().checkStaffSecurity(player, account, ip);
                                if (plugin.getSentinelBridge() != null) {
                                    plugin.getSentinelBridge().emitAuthUpdate(player, true);
                                }
                                Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, true));
                                player.sendMessage(messages.getMessageNoPrefix("premium.auto-login"));
                            });
                            return;
                        }
                    }
                } catch (SQLException e) {
                    plugin.getLogger().severe("Database error while checking standalone premium account: " + e.getMessage());
                }

                handleNormalJoin(player, ip);

                // Check pending 2FA requests for admins
                if (player.hasPermission("crafterslogin.admin.2fa") || player.isOp()) {
                    java.util.Set<String> pending = plugin.getTwoFactorService().getPendingRemovals();
                    if (!pending.isEmpty()) {
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline()) {
                                player.sendMessage(messages.colorize("&c[2FA Admin] &eHay " + pending.size() + " solicitudes de remoción de 2FA pendientes."));
                                for (String req : pending) {
                                    player.sendMessage(messages.colorize("&7- &b" + req));
                                }
                            }
                        }, 20L); // 1 second delay so they see it after login
                    }
                }
            });
        }, 5L); // Wait 5 ticks (250ms) for Velocity plugin message to arrive
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        // Decrement concurrent IP counter
        if (player.getAddress() != null) {
            String ip = player.getAddress().getAddress().getHostAddress();
            AtomicInteger count = concurrentPerIp.get(ip);
            if (count != null) {
                int remaining = count.decrementAndGet();
                if (remaining <= 0) concurrentPerIp.remove(ip);
            }
        }
        // Clear premium authentication on disconnect
        plugin.clearPremiumAuthentication(player.getUniqueId());
    }

    private void handleNormalJoin(Player player, String ip) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            if (!player.isOnline()) return;
            try {
                // Use username lookup for non-premium servers (UUID changes each session)
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());

                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!player.isOnline()) return;
                    // Inventory & Location Isolation
                    spawnManager.isolatePlayer(player);

                    // Teleport to appropriate spawn based on registration status
                    if (accountOpt.isPresent()) {
                        // Registered player - teleport to login spawn
                        if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.AUTH)) {
                            spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.AUTH);
                        } else if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                            spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                        }
                    } else {
                        // Unregistered player - teleport to auth spawn (limbo)
                        if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.AUTH)) {
                            spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.AUTH);
                        } else if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                            spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                        }
                    }

                    // Open SIGN or send chat prompt based on config
                    String authMode = plugin.getConfig().getString("authentication.type", "CHAT").trim();

                    if (authMode.equalsIgnoreCase("SIGN")) {
                        // SIGN Mode: tell the player to use /login or /register to open the sign
                        if (accountOpt.isPresent()) {
                            player.sendMessage(messages.getMessage("gui.prompt-login"));
                        } else {
                            player.sendMessage(messages.getMessage("gui.prompt-register"));
                        }
                    } else {
                        // CHAT Mode: Send ONLY login or register prompt message
                        if (accountOpt.isPresent()) {
                            player.sendMessage(messages.getMessage("login.prompt", "player", player.getName()));
                        } else {
                            player.sendMessage(messages.colorize(messages.get("register.prompt")));
                        }
                    }

                    // Start kick timer (only if enable-login-timeout is true)
                    int kickAfter = plugin.getConfig().getInt("security.kick-after-seconds", 60);
                    boolean timeoutEnabled = plugin.getConfig().getBoolean("security.enable-login-timeout", true);
                    if (timeoutEnabled && kickAfter > 0) {
                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            if (player.isOnline() && !plugin.isAuthenticated(player.getUniqueId())) {
                                player.kickPlayer(messages.getMessageNoPrefix("kick.timeout", "seconds", String.valueOf(kickAfter)));
                            }
                        }, kickAfter * 20L);
                    }

                    // Start action bar countdown (only if timeout is enabled)
                    if (timeoutEnabled && plugin.getConfig().getBoolean("ui.actionbar-countdown", true)) {
                        startActionBarCountdown(player, kickAfter, accountOpt.isPresent());
                    }
                });

            } catch (SQLException e) {
                plugin.getLogger().severe("Database error on join: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    player.kickPlayer(messages.getMessageNoPrefix("errors.database-kick")));
            }
        });
    }

    private void startActionBarCountdown(Player player, int seconds, boolean isLogin) {
        // Respect the actionbar.enabled config toggle
        if (!plugin.getConfig().getBoolean("actionbar.enabled", true)) {
            return;
        }
        new org.bukkit.scheduler.BukkitRunnable() {
            int remaining = seconds;

            @Override
            public void run() {
                if (!player.isOnline() || plugin.isAuthenticated(player.getUniqueId())) {
                    this.cancel();
                    return;
                }

                if (remaining <= 0) {
                    this.cancel();
                    return;
                }

                // Send action bar message using Spigot API
                String message = isLogin ?
                    messages.getMessageNoPrefix("actionbar.login-countdown", "seconds", String.valueOf(remaining)) :
                    messages.getMessageNoPrefix("actionbar.register-countdown", "seconds", String.valueOf(remaining));

                player.spigot().sendMessage(ChatMessageType.ACTION_BAR, new TextComponent(message));

                remaining--;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }
}