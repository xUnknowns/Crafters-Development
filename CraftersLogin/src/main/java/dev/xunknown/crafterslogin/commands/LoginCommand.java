package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.PasswordUtils;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

public class LoginCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;
    private final SessionManager sessionManager;
    private final dev.xunknown.crafterslogin.managers.SpawnManager spawnManager;

    public LoginCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();
        this.sessionManager = plugin.getSessionManager();
        this.spawnManager = plugin.getSpawnManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("This command can only be run by a player.");
            return true;
        }

        String authMode = plugin.getConfig().getString("authentication.type", "CHAT").trim();
        if (authMode.equalsIgnoreCase("SIGN")) {
            plugin.getSignLoginManager().openLoginSign(player);
            return true;
        }

        if (args.length != 1) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                boolean isRegistered = false;
                try {
                    isRegistered = database.getAccountByUsername(player.getName()).isPresent();
                } catch (Exception ignored) {}
                
                boolean finalIsRegistered = isRegistered;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (!finalIsRegistered) {
                        player.sendMessage(messages.getMessageNoPrefix("login.not-registered"));
                    } else {
                        player.sendMessage(messages.getMessageNoPrefix("login.usage"));
                    }
                });
            });
            return true;
        }

        String ip = player.getAddress().getAddress().getHostAddress();

        // Check Brute Force Bans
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

        if (plugin.isAuthenticated(player.getUniqueId())) {
            player.sendMessage(messages.getMessageNoPrefix("login.already-logged-in"));
            return true;
        }

        String password = args[0];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                // Use username lookup for non-premium authentication
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());

                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("login.not-registered")));
                    return;
                }

                PlayerAccount account = accountOpt.get();

                // Verify password
                if (!PasswordUtils.verifyPassword(password, account.getPassword())) {
                    plugin.getBruteForceManager().recordFailedAttempt(ip);

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerFailedLoginEvent(player));
                        player.sendMessage(messages.getMessageNoPrefix("login.wrong-password", "attempts", "0")); // Legacy param, ignored
                        
                        // Let BruteForceManager handle kicking if they reached a limit (we just log them or kick them)
                        String checkBan = plugin.getBruteForceManager().checkIp(ip);
                        if (checkBan != null) {
                            String msg = messages.getMessageNoPrefix(checkBan);
                            if (checkBan.equals("security.brute-force-temp-ban")) {
                                msg = msg.replace("%crafterslogin_minutes%", String.valueOf(plugin.getBruteForceManager().getRemainingMinutes(ip)));
                            }
                            player.kickPlayer(msg);
                        }
                    });
                    return;
                }

                // Correct password
                plugin.getBruteForceManager().recordSuccessfulLogin(ip);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    // Check for 2FA
                    if (player.hasPermission("crafterslogin.2fa")) {
                        if (account.getTotpSecret() != null && !account.getTotpSecret().isEmpty()) {
                            // Require 2FA code
                            plugin.setPending2FA(player.getUniqueId(), true);
                            player.sendMessage(messages.getMessageNoPrefix("2fa.verify-required"));
                            return;
                        } else {
                            // Recommend 2FA
                            player.sendMessage(messages.getMessageNoPrefix("2fa.recommend"));
                        }
                    }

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
                    if (spawnManager.hasSpawn(dev.xunknown.crafterslogin.models.SpawnType.JOIN)) {
                        spawnManager.teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                    }
                    if (plugin.getSentinelBridge() != null) {
                        plugin.getSentinelBridge().emitAuthUpdate(player, true);
                    }

                    Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, false));

                    // Send success messages - no prefix
                    player.sendMessage(messages.getMessageNoPrefix("login.success", "player", player.getName()));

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
                plugin.getLogger().severe("Database error during login: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    player.sendMessage(messages.getMessageNoPrefix("errors.generic")));
            }
        });

        return true;
    }
}
