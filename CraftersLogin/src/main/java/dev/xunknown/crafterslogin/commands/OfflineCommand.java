package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

/**
 * /offline command - Switch to password authentication (disable premium auto-login)
 * Note: Premium mode is now managed via Velocity proxy and database
 */
public class OfflineCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final MessageManager messages;
    private final DatabaseManager database;

    public OfflineCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.messages = plugin.getMessageManager();
        this.database = plugin.getDatabase();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getMessage("admin.no-console"));
            return true;
        }

        if (!plugin.isAuthenticated(player.getUniqueId())) {
            player.sendMessage(messages.getMessage("login.prompt", "player", player.getName()));
            return true;
        }

        // Check if premium via database
        try {
            Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());
            if (accountOpt.isEmpty() || !accountOpt.get().isPremium()) {
                player.sendMessage(messages.getMessageNoPrefix("offline.not-premium"));
                return true;
            }

            // Note: To actually disable premium, use /premium disable <player> from console
            // This command just informs the player
            player.sendMessage(messages.getMessageNoPrefix("offline.admin-required"));
            player.sendMessage(messages.getMessageNoPrefix("offline.admin-command", "player", player.getName()));
            
        } catch (SQLException e) {
            player.sendMessage(messages.getMessageNoPrefix("offline.error"));
        }

        return true;
    }
}
