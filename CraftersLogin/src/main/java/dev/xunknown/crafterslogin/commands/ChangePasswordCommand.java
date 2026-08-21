package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.PasswordUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

public class ChangePasswordCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;

    public ChangePasswordCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getMessage("admin.no-console"));
            return true;
        }

        if (!plugin.isAuthenticated(player.getUniqueId())) {
            player.sendMessage(messages.getMessageNoPrefix("login.prompt", "player", player.getName()));
            return true;
        }

        if (args.length != 3) {
            player.sendMessage(messages.getMessageNoPrefix("changepassword.usage"));
            return true;
        }

        String oldPassword = args[0];
        String newPassword = args[1];
        String confirmPassword = args[2];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                // Use username lookup which is more reliable than UUID
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());

                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("login.not-registered")));
                    return;
                }

                PlayerAccount account = accountOpt.get();

                // Verify old password
                if (!PasswordUtils.verifyPassword(oldPassword, account.getPassword())) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("changepassword.wrong-old-password")));
                    return;
                }

                // Check new passwords match
                if (!newPassword.equals(confirmPassword)) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.password-mismatch")));
                    return;
                }

                // Validate new password
                int minLen = plugin.getConfig().getInt("password.min-length", 6);
                int maxLen = plugin.getConfig().getInt("password.max-length", 32);
                String regex = plugin.getConfig().getString("password.strength-regex", "");

                if (newPassword.length() < minLen) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.password-too-short", "min", String.valueOf(minLen))));
                    return;
                }

                if (newPassword.length() > maxLen) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.password-too-long", "max", String.valueOf(maxLen))));
                    return;
                }

                if (!regex.isEmpty() && !newPassword.matches(regex)) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessageNoPrefix("register.password-too-simple")));
                    return;
                }

                // Check HIBP
                plugin.getHibpService().isPasswordCompromised(newPassword).thenAccept(compromised -> {
                    if (compromised) {
                        Bukkit.getScheduler().runTask(plugin, () -> 
                            player.sendMessage(messages.getMessageNoPrefix("register.password-compromised", "password", "A leaked password was detected! Please choose a safer one.")));
                        return;
                    }

                    try {
                        // Hash and save new password
                        String algorithm = plugin.getConfig().getString("password.algorithm", "BCRYPT");
                        int bcryptRounds = plugin.getConfig().getInt("password.bcrypt-rounds", 10);
                        String hashedPassword = PasswordUtils.hashPassword(newPassword, algorithm, bcryptRounds);

                        account.setPassword(hashedPassword);
                        database.updateAccount(account);

                        // Remove session and authentication
                        plugin.removeAuthenticated(player.getUniqueId());
                        try {
                            database.deleteSession(player.getUniqueId());
                        } catch (SQLException ignored) {
                            // Session might not exist
                        }

                        Bukkit.getScheduler().runTask(plugin, () -> {
                            player.sendMessage(messages.getMessageNoPrefix("changepassword.success"));
                            // Kick player to force re-login with new password
                            player.kickPlayer(messages.getMessageNoPrefix("changepassword.kick-message"));
                        });

                    } catch (SQLException e) {
                        plugin.getLogger().severe("Database error: " + e.getMessage());
                        Bukkit.getScheduler().runTask(plugin, () ->
                            player.sendMessage(messages.getMessageNoPrefix("errors.generic")));
                    }
                });

            } catch (SQLException e) {
                plugin.getLogger().severe("Database error: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    player.sendMessage(messages.getMessageNoPrefix("errors.generic")));
            }
        });

        return true;
    }
}
