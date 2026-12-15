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
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.use")) {
            sender.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        if (args.length == 0) {
            // Entering staff mode swaps the inventory, so the sender has to be a player.
            if (!(sender instanceof Player player)) {
                sender.sendMessage(configManager.getMessage("general.must-be-player"));
                return true;
            }
            if (staffManager.isInStaffMode(player)) {
                staffManager.disableStaffMode(player);
            } else {
                staffManager.enableStaffMode(player);
            }
            return true;
        }

        String subCommand = args[0].toLowerCase();

        // /staff log only prints text, so the console reads it too.
        if (subCommand.equals("log")) {
            sendActivityLog(sender, args);
            return true;
        }

        boolean opensMenu = subCommand.equals("list")
                || subCommand.equals("players")
                || subCommand.equals("reports");

        // An unknown subcommand used to fall through to the staff-mode toggle; it now prints the
        // usage instead, for a player and for the console alike.
        if (!opensMenu && !subCommand.equals("chat")) {
            sender.sendMessage(configManager.getMessage("commands.staff.usage",
                    "&eUsage: /staff [list|players|reports|chat|log <page>]"));
            return true;
        }

        if (!(sender instanceof Player player)) {
            // The remaining subcommands open a menu or toggle the sender's own session.
            sender.sendMessage(configManager.getMessage(
                    opensMenu ? "general.menu-player-only" : "general.must-be-player",
                    opensMenu
                            ? "&cThat command opens a menu, so only a player can run it."
                            : "&cOnly a player can run this command."));
            return true;
        }

        switch (subCommand) {
            case "list":
                if (com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.list")) {
                    player.openInventory(new com.craftersstaff.plugin.utils.StaffMenuBuilder(plugin).createStaffListMenu());
                } else {
                    player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                }
                return true;

            case "chat":
                if (com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.chat")) {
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
                if (com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.players")) {
                    player.openInventory(new com.craftersstaff.plugin.utils.StaffMenuBuilder(plugin).createPlayerListMenu());
                } else {
                    player.sendMessage(configManager.getMessage("general.no-permission"));
                }
                return true;

            case "reports":
                if (com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.report.admin")) {
                    reportManager.openReportsMenu(player);
                } else {
                    player.sendMessage(configManager.getMessage("general.no-permission"));
                }
                return true;

            default:
                sender.sendMessage(configManager.getMessage("commands.staff.usage",
                        "&eUsage: /staff [list|players|reports|chat|log <page>]"));
                return true;
        }
    }

    /**
     * {@code /staff log [page]}.
     *
     * <p>It is a plain text listing, so it answers the console as well; the pagination only moves
     * the offset the core is asked for.</p>
     */
    private void sendActivityLog(CommandSender sender, String[] args) {
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.staffpass.log")) {
            sender.sendMessage(configManager.getMessage("general.no-permission"));
            return;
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
            sender.sendMessage(ColorUtils.translate("&cThe activity log is unavailable: the database is not connected."));
            return;
        }

        // The limit and the offset are two separate arguments in the core; the old JDBC call
        // passed the page where the limit belongs.
        client.logs(10, (finalPage - 1) * 10).whenComplete((lines, failure) ->
                org.bukkit.Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        sender.sendMessage(ColorUtils.translate("&cCould not read the activity log: " + failure.getMessage()));
                        return;
                    }
                    if (sender instanceof Player viewer && !viewer.isOnline()) {
                        return;
                    }
                    sender.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                    sender.sendMessage(ColorUtils.translate("&6&lStaff Activity Log &7(Page " + finalPage + ")"));
                    if (lines.isEmpty()) {
                        if (finalPage == 1) {
                            sender.sendMessage(ColorUtils.translate("&7No staff actions have been recorded yet."));
                        } else {
                            sender.sendMessage(ColorUtils.translate("&7No staff actions found on this page."));
                        }
                    } else {
                        java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("dd/MM/yyyy HH:mm");
                        for (RecordsWire.LogLine entry : lines) {
                            String date = sdf.format(new java.util.Date(entry.created()));
                            String line = "&e#" + entry.id() + " &7[" + date + "] &f" + entry.name() + " &7» &b" + entry.action() + "&7: &f" + entry.details();
                            sender.sendMessage(ColorUtils.translate(line));
                        }
                    }
                    sender.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                }));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            List<String> subCommands = new ArrayList<>();
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.list")) subCommands.add("list");
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.chat")) subCommands.add("chat");
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.players")) subCommands.add("players");
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.report.admin")) subCommands.add("reports");
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.staffpass.log")) subCommands.add("log");

            StringUtil.copyPartialMatches(args[0], subCommands, completions);
        }
        Collections.sort(completions);
        return completions;
    }
}
