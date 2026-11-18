package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.RecordsWire;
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


@Singleton
public class StaffCommand implements TabExecutor {

    private final CraftersStaffPlugin plugin;
    private final StaffManager staffManager;
    private final ConfigManager configManager;
    private final ReportManager reportManager;

    @Inject
    public StaffCommand(CraftersStaffPlugin plugin, StaffManager staffManager, ConfigManager configManager, ReportManager reportManager) {
        this.plugin = plugin;
        this.staffManager = staffManager;
        this.configManager = configManager;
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
                    final int finalPage = Math.max(1, page);
                    RecordsClient client = plugin.getRecords();
                    if (client == null || !client.isReady()) {
                        player.sendMessage(ColorUtils.translate("&cThe activity log is unavailable: the database is not connected."));
                        return true;
                    }
                    // The limit and the offset are two separate arguments in the core; the old
                    // JDBC call passed the page where the limit belongs.
                    client.logs(10, (finalPage - 1) * 10).whenComplete((lines, failure) ->
                            org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                                if (failure != null) {
                                    player.sendMessage(ColorUtils.translate("&cCould not read the activity log: " + failure.getMessage()));
                                    return;
                                }
                                if (!player.isOnline()) {
                                    return;
                                }
                                player.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                                player.sendMessage(ColorUtils.translate("&6&lStaff Activity Log &7(Page " + finalPage + ")"));
                                if (lines.isEmpty()) {
                                    if (finalPage == 1) {
                                        player.sendMessage(ColorUtils.translate("&7No staff actions have been recorded yet."));
                                    } else {
                                        player.sendMessage(ColorUtils.translate("&7No staff actions found on this page."));
                                    }
                                } else {
                                    java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm");
                                    for (RecordsWire.LogLine entry : lines) {
                                        String date = sdf.format(new java.util.Date(entry.created()));
                                        String line = "&e#" + entry.id() + " &7[" + date + "] &f" + entry.name() + " &7» &b" + entry.action() + "&7: &f" + entry.details();
                                        player.sendMessage(ColorUtils.translate(line));
                                    }
                                }
                                player.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                            }));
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
