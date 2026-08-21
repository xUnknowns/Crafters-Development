package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.DatabaseManager;
import com.craftersstaff.plugin.utils.ColorUtils;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.managers.ReportManager;
import com.craftersstaff.plugin.managers.StaffManager;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CompletableFuture;

@Singleton
public class StaffCommand implements TabExecutor {

    private final CraftersStaffPlugin plugin;
    private final StaffManager staffManager;
    private final ConfigManager configManager;
    private final DatabaseManager databaseManager;
    private final ReportManager reportManager;

    @Inject
    public StaffCommand(CraftersStaffPlugin plugin, StaffManager staffManager, ConfigManager configManager, DatabaseManager databaseManager, ReportManager reportManager) {
        this.plugin = plugin;
        this.staffManager = staffManager;
        this.configManager = configManager;
        this.databaseManager = databaseManager;
        this.reportManager = reportManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.must-be-player"));
            return true;
        }

        Player player = (Player) sender;

        if (!player.hasPermission("craftersstaff.use")) {
            player.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        if (args.length > 0) {
            String subCommand = args[0].toLowerCase();

            switch (subCommand) {
                case "list":
                    if (player.hasPermission("craftersstaff.list")) {
                        player.openInventory(new com.craftersstaff.plugin.utils.StaffMenuBuilder(plugin).createStaffListMenu());
                    } else {
                        player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                    }
                    return true;

                case "chat":
                    if (player.hasPermission("craftersstaff.chat")) {
                        if (staffManager.isStaffChat(player)) {
                            staffManager.setStaffChat(player, false);
                        } else {
                            staffManager.setStaffChat(player, true);
                        }
                    } else {
                        player.sendMessage(configManager.getMessage("general.no-permission"));
                    }
                    return true;

                case "players":
                    if (player.hasPermission("craftersstaff.players")) {
                        player.openInventory(new com.craftersstaff.plugin.utils.StaffMenuBuilder(plugin).createPlayerListMenu());
                    } else {
                        player.sendMessage(configManager.getMessage("general.no-permission"));
                    }
                    return true;

                case "reports":
                    if (player.hasPermission("craftersstaff.report.admin")) {
                        reportManager.openReportsMenu(player);
                    } else {
                        player.sendMessage(configManager.getMessage("general.no-permission"));
                    }
                    return true;

                case "log":
                    if (!player.hasPermission("craftersstaff.staffpass.log")) {
                        player.sendMessage(configManager.getMessage("general.no-permission"));
                        return true;
                    }
                    int page = 1;
                    if (args.length > 1) {
                        try {
                            page = Integer.parseInt(args[1]);
                        } catch (NumberFormatException ignored) {
                            page = 1;
                        }
                    }
                    final int finalPage = page;
                    databaseManager.getStaffLogs(finalPage, 10).thenAccept(logs -> {
                        org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                            player.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                            player.sendMessage(ColorUtils.translate("&6&lStaff Activity Log &7(Page " + finalPage + ")"));
                            if (logs.isEmpty()) {
                                if (finalPage == 1) {
                                    player.sendMessage(ColorUtils.translate("&7No staff actions have been recorded yet."));
                                } else {
                                    player.sendMessage(ColorUtils.translate("&7No staff actions found on this page."));
                                }
                            } else {
                                java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm");
                                for (DatabaseManager.StaffLogEntry entry : logs) {
                                    String date = sdf.format(new java.util.Date(entry.getTimestamp()));
                                    String line = "&e#" + entry.getId() + " &7[" + date + "] &f" + entry.getPlayerName() + " &7» &b" + entry.getAction() + "&7: &f" + entry.getDetails();
                                    player.sendMessage(ColorUtils.translate(line));
                                }
                            }
                            player.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                        });
                    });
                    return true;
            }
        }

        if (staffManager.isInStaffMode(player)) {
            staffManager.disableStaffMode(player);
        } else {
            staffManager.enableStaffMode(player);
        }

        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            List<String> subCommands = new ArrayList<>();
            if (sender.hasPermission("craftersstaff.list")) subCommands.add("list");
            if (sender.hasPermission("craftersstaff.chat")) subCommands.add("chat");
            if (sender.hasPermission("craftersstaff.players")) subCommands.add("players");
            if (sender.hasPermission("craftersstaff.report.admin")) subCommands.add("reports");
            if (sender.hasPermission("craftersstaff.staffpass.log")) subCommands.add("log");

            StringUtil.copyPartialMatches(args[0], subCommands, completions);
        }
        Collections.sort(completions);
        return completions;
    }
}
