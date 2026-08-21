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
import java.util.regex.Pattern;

import org.bukkit.command.TabCompleter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class RecoveryCommand implements CommandExecutor, TabCompleter {

    private final CraftersLogin plugin;
    // Simple email regex validation
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[A-Za-z0-9+_.-]+@(.+)$");

    public RecoveryCommand(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }

        String subCommand = args[0].toLowerCase();

        switch (subCommand) {
            case "set" -> handleSetEmail(sender, args);
            case "request" -> handleRequest(sender, args);
            case "confirm" -> handleConfirm(sender, args);
            default -> sendUsage(sender);
        }

        return true;
    }

    private void handleSetEmail(CommandSender sender, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can set their email.");
            return;
        }

        if (!plugin.isAuthenticated(player.getUniqueId())) {
            player.sendMessage(plugin.getMessageManager().getMessage("recovery.must-be-logged-in"));
            return;
        }

        if (args.length < 2) {
            player.sendMessage(plugin.getMessageManager().colorize("&cUsage: /recovery set <email>"));
            return;
        }

        String email = args[1];
        if (!EMAIL_PATTERN.matcher(email).matches()) {
            player.sendMessage(plugin.getMessageManager().getMessage("recovery.invalid-email"));
            return;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = plugin.getDatabase().getAccountByUsername(player.getName());
                if (accountOpt.isPresent()) {
                    PlayerAccount account = accountOpt.get();
                    account.setEmail(email);
                    plugin.getDatabase().updateAccount(account);
                    player.sendMessage(plugin.getMessageManager().getMessage("recovery.email-set"));
                }
            } catch (SQLException e) {
                player.sendMessage(plugin.getMessageManager().getMessage("admin.error"));
            }
        });
    }

    private void handleRequest(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(plugin.getMessageManager().colorize("&cUsage: /recovery request <username>"));
            return;
        }

        String username = args[1];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = plugin.getDatabase().getAccountByUsername(username);
                if (accountOpt.isEmpty()) {
                    sender.sendMessage(plugin.getMessageManager().getMessage("login.not-registered"));
                    return;
                }

                PlayerAccount account = accountOpt.get();
                if (account.getEmail() == null || account.getEmail().isEmpty()) {
                    sender.sendMessage(plugin.getMessageManager().getMessage("recovery.no-email-linked"));
                    return;
                }

                String pin = plugin.getRecoveryManager().generateRecoveryPin(username);
                
                String html = "<h2>CraftersLogin - Password Recovery</h2>" +
                              "<p>Hello <b>" + username + "</b>,</p>" +
                              "<p>You requested a password reset. Your recovery PIN is:</p>" +
                              "<h3>" + pin + "</h3>" +
                              "<p>Use this command in-game to reset your password:</p>" +
                              "<p><code>/recovery confirm " + pin + " <new_password></code></p>" +
                              "<p><i>If you didn't request this, ignore this email.</i></p>";

                plugin.getMailerService().sendEmailAsync(account.getEmail(), "Minecraft Password Recovery", html);
                
                sender.sendMessage(plugin.getMessageManager().getMessage("recovery.email-sent"));
                
            } catch (SQLException e) {
                sender.sendMessage(plugin.getMessageManager().getMessage("admin.error"));
            }
        });
    }

    private void handleConfirm(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(plugin.getMessageManager().colorize("&cUsage: /recovery confirm <code> <new_password>"));
            return;
        }

        // We assume the sender is a Player because they need to be on the server to run this command
        // But we allow recovering your own name or another name? Usually it's your own name.
        if (!(sender instanceof Player player)) {
            sender.sendMessage("Only players can confirm recovery.");
            return;
        }

        String code = args[1];
        String newPassword = args[2];

        // Check password complexity (if enabled)
        if (plugin.getConfig().getBoolean("security.password-complexity.enabled", true)) {
            int minLen = plugin.getConfig().getInt("security.password-complexity.min-length", 8);
            if (newPassword.length() < minLen) {
                player.sendMessage(plugin.getMessageManager().getMessage("register.password-too-simple"));
                return;
            }
        }

        if (!plugin.getRecoveryManager().validateRecoveryPin(player.getName(), code)) {
            player.sendMessage(plugin.getMessageManager().getMessage("recovery.invalid-code"));
            return;
        }

        String hashed = at.favre.lib.crypto.bcrypt.BCrypt.withDefaults().hashToString(12, newPassword.toCharArray());

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = plugin.getDatabase().getAccountByUsername(player.getName());
                if (accountOpt.isPresent()) {
                    PlayerAccount account = accountOpt.get();
                    account.setPassword(hashed);
                    plugin.getDatabase().updateAccount(account);
                    
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(plugin.getMessageManager().getMessage("recovery.password-changed"));
                        // Authenticate them immediately
                        plugin.getSessionManager().createSession(player.getUniqueId(), player.getAddress().getAddress().getHostAddress());
                        plugin.setAuthenticated(player.getUniqueId(), true);
                        plugin.getSpawnManager().restoreInventoryAndVisibility(player);
                    });
                }
            } catch (SQLException e) {
                player.sendMessage(plugin.getMessageManager().getMessage("admin.error"));
            }
        });
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage("§cUsage: /recovery <set|request|confirm>");
        sender.sendMessage("§7- §e/recovery set <email> §7- Registers your email.");
        sender.sendMessage("§7- §e/recovery request §7- Requests a password reset code.");
        sender.sendMessage("§7- §e/recovery confirm <code> <newpassword> §7- Resets your password.");
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("set", "request", "confirm").stream()
                .filter(s -> s.startsWith(args[0].toLowerCase()))
                .collect(Collectors.toList());
        }
        return new ArrayList<>();
    }
}
