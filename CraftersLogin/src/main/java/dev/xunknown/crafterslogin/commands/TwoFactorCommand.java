package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.services.TwoFactorService;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.Optional;

import org.bukkit.command.TabCompleter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class TwoFactorCommand implements CommandExecutor, TabCompleter {

    private final CraftersLogin plugin;
    private final MessageManager messages;
    private final DatabaseManager database;
    private final TwoFactorService twoFactorService;

    public TwoFactorCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.messages = plugin.getMessageManager();
        this.database = plugin.getDatabase();
        this.twoFactorService = plugin.getTwoFactorService();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getMessage("admin.no-console"));
            return true;
        }

        if (!player.hasPermission("crafterslogin.2fa")) {
            player.sendMessage(messages.getMessage("errors.no-permission"));
            return true;
        }

        if (args.length == 0) {
            player.sendMessage(messages.getMessage("2fa.usage"));
            return true;
        }

        String subCommand = args[0].toLowerCase();

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                if (subCommand.equals("approve") || subCommand.equals("force-remove") || subCommand.equals("reset")) {
                    handleAdminCommands(player, subCommand, args);
                    return;
                }

                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());
                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () -> 
                        player.sendMessage(messages.getMessageNoPrefix("login.not-registered")));
                    return;
                }

                PlayerAccount account = accountOpt.get();

                switch (subCommand) {
                    case "start":
                        handleStart(player, account);
                        break;
                    case "confirm":
                        if (args.length < 2) {
                            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.usage-confirm")));
                            return;
                        }
                        handleConfirm(player, account, args[1]);
                        break;
                    case "verify":
                        if (args.length < 2) {
                            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.usage-verify")));
                            return;
                        }
                        handleVerify(player, account, args[1]);
                        break;
                    case "requestremove":
                        handleRequestRemove(player, account);
                        break;
                    default:
                        Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessage("2fa.usage")));
                        break;
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Database error in 2FA command: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessage("errors.generic")));
            }
        });

        return true;
    }

    private void handleStart(Player player, PlayerAccount account) {
        if (account.getTotpSecret() != null && !account.getTotpSecret().isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.already-setup")));
            return;
        }

        if (!plugin.isAuthenticated(player.getUniqueId())) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.must-login-first")));
            return;
        }

        String url = twoFactorService.generateSetupUrl(player);
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.sendMessage(messages.getMessageNoPrefix("2fa.setup-started"));
            // Can be clicked in modern clients
            player.sendMessage("§e§n" + url);
            player.sendMessage(messages.getMessageNoPrefix("2fa.setup-instructions"));
        });
    }

    private void handleConfirm(Player player, PlayerAccount account, String codeStr) {
        if (!twoFactorService.isSettingUp(player)) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.not-setting-up")));
            return;
        }

        int code;
        try {
            code = Integer.parseInt(codeStr);
        } catch (NumberFormatException e) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.invalid-code")));
            return;
        }

        String secret = twoFactorService.confirmSetup(player, code);
        if (secret != null) {
            account.setTotpSecret(secret);
            try {
                database.updateAccount(account);
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.setup-success")));
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to save 2FA secret: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessage("errors.generic")));
            }
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.invalid-code")));
        }
    }

    private void handleVerify(Player player, PlayerAccount account, String codeStr) {
        if (!plugin.isPending2FA(player.getUniqueId())) {
            if (plugin.isAuthenticated(player.getUniqueId())) {
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("login.already-logged-in")));
            } else {
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.must-login-first")));
            }
            return;
        }

        int code;
        try {
            code = Integer.parseInt(codeStr);
        } catch (NumberFormatException e) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.invalid-code")));
            return;
        }

        if (twoFactorService.verifyCode(account.getTotpSecret(), code)) {
            // Success! Finish login.
            plugin.setPending2FA(player.getUniqueId(), false);

            Bukkit.getScheduler().runTask(plugin, () -> {
                String ip = player.getAddress().getAddress().getHostAddress();
                plugin.getSessionManager().createSession(player.getUniqueId(), ip);
                plugin.setAuthenticated(player.getUniqueId(), true);

                // Notify the Proxy: this player is now network-authenticated
                if (plugin.getConfig().getBoolean("network-sessions.enabled", true)) {
                    plugin.getNetworkSessionManager().markAuthenticated(player.getUniqueId(), ip);
                    plugin.getProxyMessagingManager().sendAuthState(player);
                }

                // Check Staff Security (will freeze player if IP changed or not setup)
                plugin.getStaffSecurityManager().checkStaffSecurity(player, account, ip);

                if (plugin.getConfig().getBoolean("spawn.teleport-to-lobby", true)) {
                    plugin.getSpawnManager().teleportToSpawn(player, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
                } else if (plugin.getConfig().getBoolean("spawn.restore-position", true)) {
                    plugin.getSpawnManager().restorePlayer(player);
                }
                if (plugin.getSentinelBridge() != null) {
                    plugin.getSentinelBridge().emitAuthUpdate(player, true);
                }

                Bukkit.getPluginManager().callEvent(new dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent(player, false));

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
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessageNoPrefix("2fa.invalid-code")));
        }
    }

    private void handleRequestRemove(Player player, PlayerAccount account) {
        if (account.getTotpSecret() == null || account.getTotpSecret().isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.colorize("&cNo tienes 2FA activado.")));
            return;
        }

        twoFactorService.addRemovalRequest(player.getName());
        Bukkit.getScheduler().runTask(plugin, () -> {
            player.sendMessage(messages.getMessageNoPrefix("two-factor.request-sent"));
            
            // Notify online admins
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission("crafterslogin.admin.2fa") || online.isOp()) {
                    online.sendMessage(messages.getMessageNoPrefix("two-factor.admin-notify-pending", "player", player.getName()));
                }
            }
        });
    }

    private void handleAdminCommands(Player player, String subCommand, String[] args) throws SQLException {
        if (!player.hasPermission("crafterslogin.admin.2fa") && !player.isOp()) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessage("errors.no-permission")));
            return;
        }

        if (args.length < 2) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.colorize("&cUso: /2fa " + subCommand + " <jugador>")));
            return;
        }

        String targetName = args[1];
        Optional<PlayerAccount> targetOpt = database.getAccountByUsername(targetName);
        
        if (targetOpt.isEmpty()) {
            Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.colorize("&cEse jugador no existe en la base de datos.")));
            return;
        }

        PlayerAccount targetAccount = targetOpt.get();

        if (subCommand.equals("approve")) {
            if (!twoFactorService.hasRemovalRequest(targetName)) {
                Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.colorize("&cEse jugador no ha solicitado remover su 2FA.")));
                return;
            }
            
            targetAccount.setTotpSecret(null);
            database.updateAccount(targetAccount);
            twoFactorService.removeRemovalRequest(targetName);

            Bukkit.getScheduler().runTask(plugin, () -> {
                player.sendMessage(messages.getMessageNoPrefix("two-factor.approved-success", "player", targetAccount.getUsername()));
            });

        } else if (subCommand.equals("force-remove") || subCommand.equals("reset")) {
            targetAccount.setTotpSecret(null);
            database.updateAccount(targetAccount);
            twoFactorService.removeRemovalRequest(targetName);

            Bukkit.getScheduler().runTask(plugin, () -> {
                player.sendMessage(messages.getMessageNoPrefix("two-factor.force-removed", "player", targetAccount.getUsername()));
            });
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("start", "confirm", "verify").stream()
                .filter(s -> s.startsWith(args[0].toLowerCase()))
                .collect(Collectors.toList());
        }
        return new ArrayList<>();
    }
}
