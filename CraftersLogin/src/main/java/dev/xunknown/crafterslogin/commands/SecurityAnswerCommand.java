package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

public class SecurityAnswerCommand implements CommandExecutor {

    private final CraftersLogin plugin;

    public SecurityAnswerCommand(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.getMessageManager().getMessage("admin.no-console"));
            return true;
        }

        if (!plugin.getConfig().getBoolean("staff-security.enabled", true)) {
            player.sendMessage(plugin.getMessageManager().getMessage("errors.generic"));
            return true;
        }

        if (!player.hasPermission("crafterslogin.staff.security")) {
            player.sendMessage(plugin.getMessageManager().getMessage("errors.no-permission"));
            return true;
        }

        if (args.length == 0) {
            if (label.equalsIgnoreCase("setsecurityanswer")) {
                player.sendMessage(plugin.getMessageManager().colorize("&cUso: /setsecurityanswer <respuesta>"));
            } else {
                player.sendMessage(plugin.getMessageManager().colorize("&cUso: /securityanswer <respuesta>"));
            }
            return true;
        }

        String answer = String.join(" ", args);

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = plugin.getDatabase().getAccountByUsername(player.getName());
                if (accountOpt.isEmpty()) return;

                PlayerAccount account = accountOpt.get();

                if (label.equalsIgnoreCase("setsecurityanswer")) {
                    if (account.getSecretAnswer() != null && !account.getSecretAnswer().isEmpty()) {
                        player.sendMessage(plugin.getMessageManager().colorize("&cYa has configurado una respuesta secreta. Contacta a un administrador si deseas cambiarla."));
                        return;
                    }

                    account.setSecretAnswer(answer);
                    plugin.getDatabase().updateAccount(account);
                    plugin.getStaffSecurityManager().clearFrozen(player.getUniqueId());
                    
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("staff-security.answer-saved"));
                    });

                } else if (label.equalsIgnoreCase("securityanswer")) {
                    if (!plugin.getStaffSecurityManager().isFrozen(player.getUniqueId())) {
                        player.sendMessage(plugin.getMessageManager().colorize("&cNo tienes ninguna validación de seguridad pendiente."));
                        return;
                    }

                    if (account.getSecretAnswer() == null || account.getSecretAnswer().isEmpty()) {
                        player.sendMessage(plugin.getMessageManager().colorize("&cNo tienes una respuesta secreta configurada. Usa /setsecurityanswer."));
                        return;
                    }

                    if (account.getSecretAnswer().equalsIgnoreCase(answer)) {
                        // Correct
                        account.setLastIp(player.getAddress().getAddress().getHostAddress());
                        plugin.getDatabase().updateAccount(account);
                        plugin.getStaffSecurityManager().clearFrozen(player.getUniqueId());

                        Bukkit.getScheduler().runTask(plugin, () -> {
                            player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("staff-security.answer-correct"));
                        });
                    } else {
                        // Incorrect
                        plugin.getStaffSecurityManager().recordFailedAttempt(player);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("staff-security.answer-wrong"));
                        });
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Database error processing security answer: " + e.getMessage());
            }
        });

        return true;
    }
}
