package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.PasswordUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

public class UnregisterCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;
    private final SessionManager sessionManager;

    public UnregisterCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();
        this.sessionManager = plugin.getSessionManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getMessage("admin.no-console"));
            return true;
        }

        // Check if enabled
        // Note: This command is always available but can be restricted via permissions if needed

        if (args.length != 1) {
            player.sendMessage(messages.getMessage("unregister.usage"));
            return true;
        }

        String password = args[0];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = database.getAccountByUuid(player.getUniqueId());

                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessage("login.not-registered")));
                    return;
                }

                PlayerAccount account = accountOpt.get();

                // Verify password
                if (!PasswordUtils.verifyPassword(password, account.getPassword())) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        player.sendMessage(messages.getMessage("unregister.wrong-password")));
                    return;
                }

                // Delete account
                database.deleteAccount(player.getUniqueId());
                sessionManager.removeSession(player.getUniqueId());

                Bukkit.getScheduler().runTask(plugin, () -> {
                    plugin.removeAuthenticated(player.getUniqueId());
                    player.sendMessage(messages.getMessage("unregister.success"));
                    player.kickPlayer(messages.getMessageNoPrefix("unregister.kick-message"));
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
