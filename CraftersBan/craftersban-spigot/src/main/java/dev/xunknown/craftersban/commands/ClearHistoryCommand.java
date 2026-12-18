package dev.xunknown.craftersban.commands;

import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.utils.CommandPermissions;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class ClearHistoryCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    private final PunishmentRepository punishmentRepository;

    @Inject
    public ClearHistoryCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
        this.punishmentRepository = plugin.getPunishmentRepository();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!CommandPermissions.has(sender, "craftersban.clearhistory")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            messageManager.sendComponent(sender, "errors.usage-clearhistory");
            return true;
        }

        String sub = args[0].toLowerCase();
        switch (sub) {
            case "all": {
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        int removed = punishmentRepository.deleteAllHistory();
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (removed <= 0) {
                                messageManager.sendComponent(sender, "clearhistory.empty");
                            } else {
                                messageManager.sendComponent(sender, "clearhistory.all-success",
                                    "%craftersban_count%", String.valueOf(removed));
                            }
                        });
                    } catch (Exception e) {
                        plugin.getLogger().severe("Error clearing all punishment history: " + e.getMessage());
                        Bukkit.getScheduler().runTask(plugin, () ->
                            messageManager.sendComponent(sender, "errors.database-error"));
                    }
                });
                return true;
            }

            case "id": {
                if (args.length < 2) {
                    messageManager.sendComponent(sender, "errors.usage-clearhistory");
                    return true;
                }
                int sanctionId;
                try {
                    sanctionId = Integer.parseInt(args[1]);
                } catch (NumberFormatException ignored) {
                    messageManager.sendComponent(sender, "errors.invalid-sanction-id",
                        "%craftersban_id%", args[1]);
                    return true;
                }
                if (sanctionId <= 0) {
                    messageManager.sendComponent(sender, "errors.invalid-sanction-id",
                        "%craftersban_id%", args[1]);
                    return true;
                }

                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        Punishment existing = punishmentRepository.getPunishmentById(sanctionId);
                        boolean deleted = existing != null && punishmentRepository.deleteSanctionById(sanctionId);
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!deleted) {
                                messageManager.sendComponent(sender, "clearhistory.id-not-found",
                                    "%craftersban_id%", String.valueOf(sanctionId));
                            } else {
                                String targetName = existing.getName() != null ? existing.getName() : "N/A";
                                messageManager.sendComponent(sender, "clearhistory.id-success",
                                    "%craftersban_id%", String.valueOf(sanctionId),
                                    "%craftersban_player%", targetName,
                                    "%craftersban_type%", existing.getType() != null ? existing.getType().name() : "SANCTION");
                            }
                        });
                    } catch (Exception e) {
                        plugin.getLogger().severe("Error deleting sanction #" + sanctionId + ": " + e.getMessage());
                        Bukkit.getScheduler().runTask(plugin, () ->
                            messageManager.sendComponent(sender, "errors.database-error"));
                    }
                });
                return true;
            }

            case "player": {
                if (args.length < 2) {
                    messageManager.sendComponent(sender, "errors.usage-clearhistory");
                    return true;
                }
                String targetName = args[1];
                Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                    try {
                        UUID targetUuid = null;
                        String resolvedName = targetName;
                        Player online = Bukkit.getPlayerExact(targetName);
                        if (online != null) {
                            targetUuid = online.getUniqueId();
                            resolvedName = online.getName();
                        } else {
                            PlayerData data = punishmentRepository.getPlayerData(targetName);
                            if (data == null) {
                                data = plugin.getUuidFetcher().fetch(targetName);
                            }
                            if (data != null) {
                                targetUuid = data.getUuid();
                                resolvedName = data.getName();
                            }
                        }

                        if (targetUuid == null) {
                            Bukkit.getScheduler().runTask(plugin, () ->
                                messageManager.sendComponent(sender, "errors.player-not-found",
                                    "%craftersban_player%", targetName));
                            return;
                        }

                        int removed = punishmentRepository.deletePlayerHistory(targetUuid);
                        final String finalName = resolvedName;
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (removed <= 0) {
                                messageManager.sendComponent(sender, "history.empty",
                                    "%craftersban_player%", finalName);
                            } else {
                                messageManager.sendComponent(sender, "clearhistory.player-success",
                                    "%craftersban_player%", finalName,
                                    "%craftersban_count%", String.valueOf(removed));
                            }
                        });
                    } catch (Exception e) {
                        plugin.getLogger().severe("Error clearing player history for " + targetName + ": " + e.getMessage());
                        Bukkit.getScheduler().runTask(plugin, () ->
                            messageManager.sendComponent(sender, "errors.database-error"));
                    }
                });
                return true;
            }

            default:
                messageManager.sendComponent(sender, "errors.usage-clearhistory");
                return true;
        }
    }
}
