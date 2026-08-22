package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.database.DatabaseMigrationService;
import dev.xunknown.crafterslogin.database.PluginImportService;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.managers.SessionManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.PasswordUtils;
import dev.xunknown.crafterslogin.utils.TimeFormatter;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;

public class AdminCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MessageManager messages;
    private final SessionManager sessionManager;
    private final dev.xunknown.crafterslogin.managers.SpawnManager spawnManager;
    private final SpawnCommand spawnCommand;

    public AdminCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.messages = plugin.getMessageManager();
        this.sessionManager = plugin.getSessionManager();
        this.spawnManager = plugin.getSpawnManager();
        this.spawnCommand = new SpawnCommand(plugin, this.spawnManager);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Master permission or individual permissions
        boolean hasMasterPermission = sender.hasPermission("crafterslogin.admin");

        if (args.length == 0) {
            if (!hasMasterPermission) {
                sender.sendMessage(messages.getMessage("admin.no-permission"));
                return true;
            }
            sender.sendMessage(messages.getMessageNoPrefix("admin.title"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.reload"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.version"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.info"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.accounts"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.forcelogin"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.forcelogout"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.changepass"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.unregister"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.delete"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.dupeip"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.purge"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.spawn"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.migratedb"));
            sender.sendMessage(messages.getMessageNoPrefix("admin.help.import"));
            sender.sendMessage("§7/crafterslogin pair §f- Generate an app pairing code");
            return true;
        }

        String subCommand = args[0].toLowerCase();

        if (subCommand.equals("help")) {
            if (!sender.hasPermission("crafterslogin.help") && !hasMasterPermission) {
                sender.sendMessage(messages.getMessage("admin.no-permission"));
                return true;
            }
            sender.sendMessage(messages.getMessageNoPrefix("help.title"));
            sender.sendMessage(messages.getMessageNoPrefix("help.separator"));
            // Base commands (all players)
            sender.sendMessage(messages.getMessageNoPrefix("help.command.login"));
            sender.sendMessage(messages.getMessageNoPrefix("help.command.register"));
            sender.sendMessage(messages.getMessageNoPrefix("help.command.changepassword"));
            sender.sendMessage(messages.getMessageNoPrefix("help.command.unregister"));
            sender.sendMessage(messages.getMessageNoPrefix("help.command.recovery"));
            // Premium commands
            if (sender.hasPermission("crafterslogin.premium")) {
                sender.sendMessage(messages.getMessageNoPrefix("help.command.premium"));
                sender.sendMessage(messages.getMessageNoPrefix("help.command.offline"));
            }
            // Staff security commands
            if (sender.hasPermission("crafterslogin.staff.security") || hasMasterPermission) {
                sender.sendMessage(messages.getMessageNoPrefix("help.command.setsecurityanswer"));
                sender.sendMessage(messages.getMessageNoPrefix("help.command.securityanswer"));
            }
            // 2FA command
            if (sender.hasPermission("crafterslogin.2fa") || hasMasterPermission) {
                sender.sendMessage(messages.getMessageNoPrefix("help.command.2fa"));
            }
            // Admin commands
            if (hasMasterPermission) {
                sender.sendMessage(messages.getMessageNoPrefix("help.separator"));
                sender.sendMessage(messages.getMessageNoPrefix("help.command.admin"));
            }
            return true;
        }

        String permission = "crafterslogin.admin." + subCommand;

        // Check individual permission or master permission
        if (!hasMasterPermission && !sender.hasPermission(permission)) {
            sender.sendMessage(messages.getMessage("admin.no-permission"));
            return true;
        }

        switch (subCommand) {
            case "reload":
                return handleReload(sender);
            case "version":
                return handleVersion(sender);
            case "info":
                return handleInfo(sender, args);
            case "accounts":
                return handleAccounts(sender);
            case "forcelogin":
                return handleForceLogin(sender, args);
            case "forcelogout":
                return handleForceLogout(sender, args);
            case "changepass":
                return handleChangePass(sender, args);
            case "unregister":
                return handleUnregister(sender, args);
            case "delete":
                return handleDelete(sender, args);
            case "dupeip":
                return handleDupeIp(sender, args);
            case "purge":
                return handlePurge(sender, args);
            case "spawn":
                return handleSpawn(sender, args);
            case "migratedb":
                return handleMigrateDb(sender, args);
            case "import":
                return handleImport(sender, args);
            case "pair":
                return handlePair(sender);
            default:
                sender.sendMessage(messages.getMessage("errors.unknown-subcommand"));
                return true;
        }
    }

    private boolean handleReload(CommandSender sender) {
        plugin.reloadConfig();
        messages.loadMessages();
        sender.sendMessage(messages.getMessage("admin.reload"));
        return true;
    }

    private boolean handleVersion(CommandSender sender) {
        sender.sendMessage(messages.getMessage("admin.version-info", "version", plugin.getDescription().getVersion()));
        return true;
    }

    private boolean handleInfo(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.info"));
            return true;
        }

        String playerName = args[1];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(playerName);
                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(messages.getMessage("admin.player-not-found", "player", playerName)));
                    return;
                }

                PlayerAccount account = accountOpt.get();

                Bukkit.getScheduler().runTask(plugin, () -> {
                    // Info messages without prefix for cleaner output
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.header", "player", account.getUsername()));
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.registered", "registered", TimeFormatter.formatTimestamp(account.getRegistrationDate())));
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.last-login", "last_seen", TimeFormatter.formatTimestamp(account.getLastSeen())));
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.ip", "last_ip", account.getLastIp() != null ? account.getLastIp() : "N/A"));
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.premium", "premium", String.valueOf(account.isPremium())));
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.2fa", "2fa_enabled", String.valueOf(account.getTotpSecret() != null)));
                    sender.sendMessage(messages.getMessageNoPrefix("admin.info.footer"));
                });

            } catch (SQLException e) {
                plugin.getLogger().severe("Database error: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    sender.sendMessage(messages.getMessage("admin.error")));
            }
        });

        return true;
    }

    private boolean handleAccounts(CommandSender sender) {
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                int count = database.getAccountCount();
                int premiumCount = database.getPremiumAccountCount();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(messages.getMessage("admin.accounts-count", "count", String.valueOf(count)));
                    sender.sendMessage(messages.getMessage("admin.accounts-premium-count", "count", String.valueOf(premiumCount)));
                });
            } catch (SQLException e) {
                plugin.getLogger().severe("Database error: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    sender.sendMessage(messages.getMessage("admin.error")));
            }
        });
        return true;
    }

    private boolean handleForceLogin(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.forcelogin"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(messages.getMessage("admin.player-not-online", "player", args[1]));
            return true;
        }

        String ip = target.getAddress().getAddress().getHostAddress();
        sessionManager.createSession(target.getUniqueId(), ip);
        plugin.setAuthenticated(target.getUniqueId(), true);

        // Teleport to lobby spawn
        if (plugin.getConfig().getBoolean("spawn.teleport-to-lobby", true)) {
            spawnManager.teleportToSpawn(target, dev.xunknown.crafterslogin.models.SpawnType.JOIN);
        } else if (plugin.getConfig().getBoolean("spawn.restore-position", true)) {
            spawnManager.restorePlayer(target);
        }

        sender.sendMessage(messages.getMessage("admin.force-login-success", "player", target.getName()));
        target.sendMessage(messages.getMessage("login.success", "player", target.getName()));
        return true;
    }

    private boolean handleForceLogout(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.forcelogout"));
            return true;
        }

        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(messages.getMessage("admin.player-not-online", "player", args[1]));
            return true;
        }

        sessionManager.removeSession(target.getUniqueId());
        plugin.removeAuthenticated(target.getUniqueId());

        sender.sendMessage(messages.getMessage("admin.force-logout-success", "player", target.getName()));
        return true;
    }

    private boolean handleChangePass(CommandSender sender, String[] args) {
        if (args.length < 3) {
            sender.sendMessage(messages.getMessage("admin.usage.changepass"));
            return true;
        }

        String playerName = args[1];
        String newPassword = args[2];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(playerName);
                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(messages.getMessage("admin.player-not-found", "player", playerName)));
                    return;
                }

                PlayerAccount account = accountOpt.get();

                // Hash new password
                String algorithm = plugin.getConfig().getString("password.algorithm", "BCRYPT");
                int bcryptRounds = plugin.getConfig().getInt("password.bcrypt-rounds", 10);
                String hashedPassword = PasswordUtils.hashPassword(newPassword, algorithm, bcryptRounds);

                account.setPassword(hashedPassword);
                database.updateAccount(account);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(messages.getMessage("admin.changepass-success", "player", playerName));

                    // Kick player if online to force re-login with new password
                    Player target = Bukkit.getPlayer(playerName);
                    if (target != null) {
                        target.kickPlayer(messages.getMessageNoPrefix("admin.kick.password-changed"));
                    }
                });

            } catch (SQLException e) {
                plugin.getLogger().severe("Database error: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    sender.sendMessage(messages.getMessage("admin.error")));
            }
        });

        return true;
    }

    private boolean handleUnregister(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.unregister"));
            return true;
        }

        String playerName = args[1];

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(playerName);
                if (accountOpt.isEmpty()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(messages.getMessage("admin.player-not-found", "player", playerName)));
                    return;
                }

                PlayerAccount account = accountOpt.get();
                database.deleteAccount(account.getOfflineUuid());

                // Kick if online
                Bukkit.getScheduler().runTask(plugin, () -> {
                    Player target = Bukkit.getPlayer(playerName);
                    if (target != null) {
                        target.kickPlayer(messages.getMessageNoPrefix("admin.kick.unregistered"));
                    }
                    sender.sendMessage(messages.getMessage("admin.unregister-success", "player", playerName));
                });

            } catch (SQLException e) {
                plugin.getLogger().severe("Database error: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () ->
                    sender.sendMessage(messages.getMessage("admin.error")));
            }
        });

        return true;
    }

    private boolean handleDelete(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.delete"));
            return true;
        }

        sender.sendMessage(messages.getMessage("admin.delete-warning"));
        // Reuse unregister logic (they do the same thing)
        return handleUnregister(sender, args);
    }

    private boolean handleDupeIp(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.dupeip"));
            return true;
        }

        String target = args[1];
        Player player = Bukkit.getPlayer(target);
        String ip = player != null ? player.getAddress().getAddress().getHostAddress() : target;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                List<PlayerAccount> accounts = database.getAccountsByIp(ip);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(messages.getMessage("admin.dupeip-header", "ip", ip));
                    for (PlayerAccount acc : accounts) {
                        sender.sendMessage(messages.getMessage("admin.dupeip-entry",
                            "player", acc.getUsername(),
                            "date", TimeFormatter.formatTimestamp(acc.getRegistrationDate())));
                    }
                });
            } catch (SQLException e) {
                plugin.getLogger().severe("Database error: " + e.getMessage());
            }
        });

        return true;
    }

    private boolean handlePurge(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(messages.getMessage("admin.usage.purge"));
            return true;
        }

        try {
            int days = Integer.parseInt(args[1]);
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    int count = database.purgeInactiveAccounts(days);
                    Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(messages.getMessage("admin.purge-success",
                            "count", String.valueOf(count), "days", String.valueOf(days))));
                } catch (SQLException e) {
                    plugin.getLogger().severe("Database error: " + e.getMessage());
                }
            });
        } catch (NumberFormatException e) {
            sender.sendMessage(messages.getMessage("errors.invalid-number"));
        }

        return true;
    }

    private boolean handleSpawn(CommandSender sender, String[] args) {
        return spawnCommand.execute(sender, args);
    }

    private boolean handleMigrateDb(CommandSender sender, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage(messages.getMessage("admin.migratedb.op-only"));
            return true;
        }

        if (args.length == 2 && args[1].equalsIgnoreCase("status")) {
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    DatabaseMigrationService service = new DatabaseMigrationService(plugin);
                    DatabaseMigrationService.MigrationStatus status = service.getMigrationStatus();

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        sender.sendMessage(messages.getMessage(
                            "admin.migratedb.status.header",
                            "source", status.getSourceType(),
                            "target", status.getTargetType()
                        ));
                        sender.sendMessage(messages.getMessage(
                            "admin.migratedb.status.accounts",
                            "count", String.valueOf(status.getTargetAccounts())
                        ));
                        sender.sendMessage(messages.getMessage(
                            "admin.migratedb.status.sessions",
                            "count", String.valueOf(status.getTargetSessions())
                        ));
                        sender.sendMessage(messages.getMessage(
                            status.isTargetEmpty() ? "admin.migratedb.status.empty" : "admin.migratedb.status.not-empty"
                        ));
                    });
                } catch (Exception e) {
                    plugin.getLogger().warning("Database migration status failed: " + e.getMessage());
                    Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(messages.getMessage(
                        "admin.migratedb.failed",
                        "error", e.getMessage() != null ? e.getMessage() : "unknown error"
                    )));
                }
            });
            return true;
        }

        if (args.length != 1) {
            sender.sendMessage(messages.getMessage("admin.usage.migratedb"));
            return true;
        }

        sender.sendMessage(messages.getMessage("admin.migratedb.started"));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                DatabaseMigrationService service = new DatabaseMigrationService(plugin);
                DatabaseMigrationService.MigrationResult result = service.migrateCurrentDatabase();

                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(messages.getMessage(
                    "admin.migratedb.success",
                    "source", result.getSourceType(),
                    "target", result.getTargetType(),
                    "accounts", String.valueOf(result.getMigratedAccounts()),
                    "sessions", String.valueOf(result.getMigratedSessions())
                )));
            } catch (Exception e) {
                plugin.getLogger().warning("Database migration failed: " + e.getMessage());
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(messages.getMessage(
                    "admin.migratedb.failed",
                    "error", e.getMessage() != null ? e.getMessage() : "unknown error"
                )));
            }
        });
        return true;
    }
    private boolean handlePair(CommandSender sender) {
        dev.xunknown.crafterslogin.integration.CloudflareWorkerBridge bridge = plugin.getWorkerBridge();
        if (bridge == null || !bridge.isConnected()) {
            sender.sendMessage("§c[CraftersLogin] The Worker integration is not connected. Check worker.enabled and worker.server-secret in config.yml.");
            return true;
        }

        String code = bridge.issuePairingCode();
        if (code == null) {
            sender.sendMessage("§c[CraftersLogin] Failed to generate a pairing code.");
            return true;
        }

        sender.sendMessage("§a[CraftersLogin] Pairing code: §f§l" + code + " §a(valid for 2 minutes). Enter it in the CraftersLogin app.");
        return true;
    }

    private boolean handleImport(CommandSender sender, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage(messages.getMessage("admin.no-permission"));
            return true;
        }

        // Usage: /crafterslogin import <authme|nlogin> <jdbc-url> [user] [password]
        if (args.length < 3) {
            sender.sendMessage(messages.colorize(
                "&eUsage: &b/crafterslogin import <authme|nlogin> <jdbc-url> [db-user] [db-password]\n" +
                "&7Example (same MySQL): &f/crafterslogin import authme jdbc:mysql://localhost/authme root secret\n" +
                "&7Example (SQLite):     &f/crafterslogin import nlogin jdbc:sqlite:/path/to/nLogin.db"
            ));
            return true;
        }

        String sourceArg = args[1].toLowerCase();
        PluginImportService.SourcePlugin source;
        try {
            source = PluginImportService.SourcePlugin.valueOf(sourceArg.toUpperCase());
        } catch (IllegalArgumentException e) {
            sender.sendMessage(messages.colorize("&cUnknown source plugin. Use: authme or nlogin"));
            return true;
        }

        String jdbcUrl  = args[2];
        String dbUser   = args.length >= 4 ? args[3] : "";
        String dbPass   = args.length >= 5 ? args[4] : "";

        sender.sendMessage(messages.colorize("&eStarting import from &b" + source.name() + "&e... This may take a while."));

        final PluginImportService.SourcePlugin finalSource = source;
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Class.forName(jdbcUrl.startsWith("jdbc:mysql") ? "com.mysql.cj.jdbc.Driver"
                        : jdbcUrl.startsWith("jdbc:sqlite") ? "org.sqlite.JDBC"
                        : jdbcUrl.startsWith("jdbc:h2") ? "dev.xunknown.crafterslogin.libs.h2.Driver"
                        : "");
            } catch (ClassNotFoundException | IllegalArgumentException e) {
                // Driver might already be loaded or unknown — attempt anyway
            }

            try (java.sql.Connection conn = dbUser.isEmpty()
                    ? java.sql.DriverManager.getConnection(jdbcUrl)
                    : java.sql.DriverManager.getConnection(jdbcUrl, dbUser, dbPass)) {

                PluginImportService importService = new PluginImportService(plugin);
                PluginImportService.ImportResult result = importService.importFrom(conn, finalSource);

                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(messages.colorize(
                        "&a&lImport complete!\n" +
                        "&7Source: &f" + result.getSource().name() + "\n" +
                        "&7Imported: &a" + result.getImported() + "\n" +
                        "&7Skipped (already exist): &e" + result.getSkipped() + "\n" +
                        "&7Errors: &c" + result.getErrors()
                    ));
                });
            } catch (Exception e) {
                plugin.getLogger().log(Level.WARNING, "[Import] Failed", e);
                Bukkit.getScheduler().runTask(plugin, () ->
                    sender.sendMessage(messages.colorize("&cImport failed: &f" + e.getMessage()))
                );
            }
        });

        return true;
    }
}
