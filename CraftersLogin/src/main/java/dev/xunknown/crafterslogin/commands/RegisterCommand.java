package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SecurityManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.PasswordUtils;
import dev.xunknown.crafterslogin.utils.UUIDUtils;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

public class RegisterCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;
    private final SessionManager sessionManager;
    private final SecurityManager securityManager;
    private final dev.xunknown.crafterslogin.managers.SpawnManager spawnManager;

    public RegisterCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();
        this.sessionManager = plugin.getSessionManager();
        this.securityManager = plugin.getSecurityManager();
        this.spawnManager = plugin.getSpawnManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getMessage("admin.no-console"));
            return true;
        }

        String authMode = plugin.getConfig().getString("authentication.type", "CHAT").trim();
        if (authMode.equalsIgnoreCase("SIGN")) {
            plugin.getSignLoginManager().openRegisterSign(player);
            return true;
        }

        String ip = player.getAddress().getAddress().getHostAddress();

        // Check Brute Force Bans (maybe they failed login 10 times and are trying to register a new account to bypass)
        String bruteForceBan = plugin.getBruteForceManager().checkIp(ip);
        if (bruteForceBan != null) {
            String msg = messages.getMessageNoPrefix(bruteForceBan);
            if (bruteForceBan.equals("security.brute-force-temp-ban")) {
                msg = msg.replace("%crafterslogin_minutes%", String.valueOf(plugin.getBruteForceManager().getRemainingMinutes(ip)));
            }
            player.sendMessage(msg);
            return true;
        }

        // Check Captcha
        if (plugin.getCaptchaManager().requiresCaptcha(player, ip, plugin.getBruteForceManager())) {
            plugin.getCaptchaManager().openCaptcha(player);
            return true;
        }

        if (args.length != 2) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                boolean isRegistered = false;
                try {
                    isRegistered = database.getAccountByUsername(player.getName()).isPresent();
                } catch (Exception ignored) {}
                
                boolean finalIsRegistered = isRegistered;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (finalIsRegistered) {
                        player.sendMessage(messages.getMessageNoPrefix("register.already-registered"));
                    } else {
                        player.sendMessage(messages.getMessageNoPrefix("register.usage"));
                    }
                });
            });
            return true;
        }

        String password = args[0];
        String confirmPassword = args[1];

        // Check if already registered
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                // Check by username (case insensitive) - UUID changes in non-premium mode
                Optional<PlayerAccount> existingByName = database.getAccountByUsername(player.getName());
                if (existingByName.isPresent()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.already-registered")));
                    return;
                }

                // Check IP limit
                if (!player.hasPermission("crafterslogin.bypass.ip-limit") && !securityManager.canRegister(ip)) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.ip-limit-reached")));
                    return;
                }

                // Validate passwords match
                if (!password.equals(confirmPassword)) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.password-mismatch")));
                    return;
                }

                // Check password requirements using the new PasswordValidator
                dev.xunknown.crafterslogin.utils.PasswordValidator validator = new dev.xunknown.crafterslogin.utils.PasswordValidator(plugin);
                String errorKey = validator.validatePassword(player, password);
                if (errorKey != null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        String msg = messages.getMessageNoPrefix(errorKey);
                        // If it's the too short message, replace the length variable
                        if (errorKey.equals("security.password-too-short")) {
                            int minLen = plugin.getConfig().getInt("security.password-complexity.min-length", 8);
                            msg = msg.replace("%crafterslogin_min_length%", String.valueOf(minLen));
                        }
                        player.sendMessage(msg);
                    });
                    return;
                }

                // Check HIBP
                plugin.getHibpService().isPasswordCompromised(password).thenAccept(compromised -> {
                    if (compromised) {
                        Bukkit.getScheduler().runTask(plugin, () -> 
                            player.sendMessage(messages.getMessageNoPrefix("security.hibp-pwned")));
                        return;
                    }

                    // Hash password
                    String algorithm = plugin.getConfig().getString("password.algorithm", "BCRYPT");
                    int bcryptRounds = plugin.getConfig().getInt("password.bcrypt-rounds", 10);
                    String hashedPassword = PasswordUtils.hashPassword(password, algorithm, bcryptRounds);

                    // Create account
                    PlayerAccount account = new PlayerAccount();
                    account.setUsername(player.getName());
                    account.setUsernameLower(player.getName().toLowerCase());
                    account.setOfflineUuid(UUIDUtils.generateOfflineUUID(player.getName()));
                    account.setPassword(hashedPassword);
                    account.setLastIp(ip);
                    account.setRegistrationIp(ip);
                    account.setLastSeen(System.currentTimeMillis());
                    account.setRegistrationDate(System.currentTimeMillis());

                    try {
                        database.createAccount(account);
                        securityManager.recordRegistration(ip);

                        // Create session
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            sessionManager.createSession(player.getUniqueId(), ip);
                            plugin.setAuthenticated(player.getUniqueId(), true);

                            // Notify the Proxy: this player is now network-authenticated
                            if (plugin.getConfig().getBoolean("network-sessions.enabled", true)) {
                                plugin.getNetworkSessionManager().markAuthenticated(player.getUniqueId(), ip);
                                plugin.getProxyMessagingManager().sendAuthState(player);
                            }

                            // Check Staff Security (will freeze player if IP changed or not setup)
                            plugin.getStaffSecurityManager().checkStaffSecurity(player, account, ip);

                            spawnManager.restoreInventoryAndVisibility(player);
                            if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.FIRST_JOIN)) {
                                spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.FIRST_JOIN);
                            } else if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                                spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                            }
                            if (plugin.getSentinelBridge() != null) {
                                plugin.getSentinelBridge().emitAuthUpdate(player, true);
                            }

                            Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerRegisterEvent(player));
                            Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, false));

                            // Send messages - no prefix for success
                            player.sendMessage(messages.getMessageNoPrefix("register.success", "player", player.getName()));

                            if (plugin.getConfig().getBoolean("ui.use-title", true)) {
                                player.sendTitle(
                                    messages.getMessageNoPrefix("titles.success.title"),
                                    messages.getMessageNoPrefix("titles.success.subtitle", "player", player.getName()),
                                    10, 70, 20);
                            }

                            if (plugin.getConfig().getBoolean("ui.use-sounds", true)) {
                                player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                            }
                        });

                    } catch (SQLException e) {
                        plugin.getLogger().severe("Database error during registration: " + e.getMessage());
                        String errorMsg = e.getMessage();
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (errorMsg.contains("Unique index") || errorMsg.contains("PRIMARY KEY") ||
                                errorMsg.contains("Duplicate entry") || errorMsg.contains("violation")) {
                                player.sendMessage(messages.getMessageNoPrefix("register.already-registered"));
                            } else {
                                player.sendMessage(messages.getMessageNoPrefix("errors.generic"));
                            }
                        });
                    }
                });

            } catch (SQLException e) {
                // Initial check exception
            }
        });

        return true;
    }
}
