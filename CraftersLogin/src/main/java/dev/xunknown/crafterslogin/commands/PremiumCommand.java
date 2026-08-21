package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.managers.MessageManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.MojangAPI;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * /premium command - Activates premium mode for players
 */
public class PremiumCommand implements CommandExecutor {
    private final CraftersLogin plugin;
    private final DatabaseManager database;
    private final MojangAPI mojangAPI;
    private final MessageManager messages;

    public PremiumCommand(CraftersLogin plugin) {
        this.plugin = plugin;
        this.database = plugin.getDatabase();
        this.mojangAPI = new MojangAPI();
        this.messages = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 2 && args[0].equalsIgnoreCase("disable") && !(sender instanceof Player)) {
            return handleDisable(sender, args[1]);
        }

        if (!(sender instanceof Player player)) {
            sender.sendMessage(messages.getMessage("admin.player-only"));
            return true;
        }

        boolean proxyRequired = plugin.getProxyValidator().getProxyMode().requiresProxy();
        plugin.getLogger().info("[Premium] proxyRequired=" + proxyRequired + " (detectedSource=" + plugin.getProxyValidator().getDetectedSource() + ")");

        try {
            Optional<PlayerAccount> accountOpt = database.getAccountByUsername(player.getName());
            if (accountOpt.isPresent() && accountOpt.get().isPremium()) {
                player.sendMessage(messages.getMessage("premium.already-premium"));
                return true;
            }
        } catch (SQLException e) {
            player.sendMessage(messages.getMessage("premium.api-error"));
            return true;
        }

        if (proxyRequired) {
            player.sendMessage(messages.getMessage("premium.pending-proxy"));
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    Optional<PlayerAccount> existing = database.getAccountByUsername(player.getName());
                    PlayerAccount account;

                    if (existing.isPresent()) {
                        account = existing.get();
                        account.setPremium(true);
                        account.setPremiumUuid(null);
                        database.updateAccount(account);
                    } else {
                        account = new PlayerAccount(player.getName(), player.getUniqueId(), "", null, true);
                        database.createAccount(account);
                    }

                    notifyVelocityPremiumRequest(player.getName());
                    plugin.getLogger().info("[Premium] Requested proxy premium activation for " + player.getName());

                    Bukkit.getScheduler().runTask(plugin, () -> {
                        player.sendMessage(messages.getMessage("premium.success"));
                        player.sendMessage(messages.getMessage("premium.success-detail"));

                        if (plugin.getConfig().getBoolean("ui.use-sounds", true)) {
                            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                        }

                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            player.kickPlayer(messages.getMessageNoPrefix("premium.kick-message"));
                        }, 40L);
                    });
                } catch (SQLException e) {
                    Bukkit.getScheduler().runTask(plugin, () -> player.sendMessage(messages.getMessage("premium.database-error")));
                }
            });

            return true;
        }

        // Standalone mode: Check if FastLogin or CraftersFastAuth is installed
        boolean hasFastLogin = Bukkit.getPluginManager().getPlugin("FastLogin") != null;
        boolean hasCraftersFastAuth = Bukkit.getPluginManager().getPlugin("CraftersFastAuth") != null;

        if (hasFastLogin || hasCraftersFastAuth) {
            player.sendMessage(messages.getMessage("premium.verifying"));
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                Optional<UUID> mojangUuidOpt = mojangAPI.getUUID(player.getName()).join();
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (mojangUuidOpt.isEmpty()) {
                        player.sendMessage(messages.getMessage("premium.not-premium"));
                        return;
                    }
                    UUID mojangUuid = mojangUuidOpt.get();

                    try {
                        Optional<PlayerAccount> existing = database.getAccountByUsername(player.getName());
                        PlayerAccount account;
                        if (existing.isPresent()) {
                            account = existing.get();
                            account.setPremium(true);
                            account.setMojangUuid(mojangUuid);
                            account.setLastIp(player.getAddress().getAddress().getHostAddress());
                            account.setAutoLoginEnabled(true);
                            int days = plugin.getConfig().getInt("security.auto-login-days", 30);
                            account.setAutoLoginUntil(System.currentTimeMillis() + (days * 86400000L));
                            database.updateAccount(account);
                        } else {
                            account = new PlayerAccount(player.getName(), player.getUniqueId(), "", mojangUuid, true);
                            account.setLastIp(player.getAddress().getAddress().getHostAddress());
                            account.setAutoLoginEnabled(true);
                            int days = plugin.getConfig().getInt("security.auto-login-days", 30);
                            account.setAutoLoginUntil(System.currentTimeMillis() + (days * 86400000L));
                            database.createAccount(account);
                        }

                        // Tell FastLogin to register this player as premium
                        if (hasFastLogin) {
                            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "fastlogin premium " + player.getName());
                            plugin.getLogger().info("[Premium] " + player.getName() + " activated premium mode via FastLogin (UUID: " + mojangUuid + ")");
                        } else {
                            plugin.getLogger().info("[Premium] " + player.getName() + " activated premium mode via CraftersFastAuth (UUID: " + mojangUuid + ")");
                        }

                        player.sendMessage(messages.getMessage("premium.success"));
                        player.sendMessage(messages.getMessage("premium.success-detail"));

                        if (plugin.getConfig().getBoolean("ui.use-sounds", true)) {
                            player.playSound(player.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 1.0f, 1.0f);
                        }

                        Bukkit.getScheduler().runTaskLater(plugin, () -> {
                            player.kickPlayer(messages.getMessageNoPrefix("premium.kick-message"));
                        }, 40L);

                    } catch (SQLException e) {
                        player.sendMessage(messages.getMessage("premium.activation-error"));
                    }
                });
            });
        } else {
            // Standalone sin plugin de auth premium
            player.sendMessage(messages.colorize("&cError: CraftersFastAuth or FastLogin plugin is required for premium mode in standalone servers. Please install it."));
        }

        return true;
    }

    private boolean handleDisable(CommandSender sender, String targetName) {
        // tu código original de disable (sin cambios)
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                Optional<PlayerAccount> accountOpt = database.getAccountByUsername(targetName);
                if (accountOpt.isEmpty() || !accountOpt.get().isPremium()) {
                    Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(messages.getMessage("admin.premium-disable-fail", "player", targetName)));
                    return;
                }
                PlayerAccount account = accountOpt.get();
                account.setPremium(false);
                account.setPremiumUuid(null);
                database.updateAccount(account);
                notifyVelocityDisable(targetName);
                Bukkit.getScheduler().runTask(plugin, () -> {
                    sender.sendMessage(messages.getMessage("admin.premium-disabled", "player", targetName));
                    Player target = Bukkit.getPlayerExact(targetName);
                    if (target != null && target.isOnline()) target.kickPlayer(messages.get("premium.kick-disabled"));
                });
            } catch (SQLException e) {
                Bukkit.getScheduler().runTask(plugin, () -> sender.sendMessage(messages.getMessage("premium.database-error")));
            }
        });
        return true;
    }

    private void notifyVelocityPremiumRequest(String username) {
        if (!plugin.getProxyValidator().getProxyMode().requiresProxy()) return;
        Player player = Bukkit.getPlayerExact(username);
        if (player == null || !player.isOnline()) {
            return;
        }

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream dos = new DataOutputStream(baos);
            dos.writeUTF("request-enable-premium");
            dos.writeUTF(username);

            player.sendPluginMessage(plugin, "crafterslogin:premium", baos.toByteArray());
            plugin.getLogger().info("[Premium] Sent proxy premium request for " + username);
        } catch (Exception e) {
            plugin.getLogger().warning("[Premium] Failed to send proxy premium request: " + e.getMessage());
        }
    }

    private void notifyVelocityDisable(String username) {
        if (!plugin.getProxyValidator().getProxyMode().requiresProxy()) return;
        // Send plugin message to Velocity proxy to notify about premium deactivation
        Player player = Bukkit.getPlayerExact(username);
        if (player == null || !player.isOnline()) {
            return;
        }

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream dos = new DataOutputStream(baos);
            dos.writeUTF("disable-premium");
            dos.writeUTF(username);

            player.sendPluginMessage(plugin, "crafterslogin:premium", baos.toByteArray());
            plugin.getLogger().info("[Premium] Notified Velocity about premium deactivation for " + username);
        } catch (Exception e) {
            plugin.getLogger().warning("[Premium] Failed to notify Velocity: " + e.getMessage());
        }
    }
}
