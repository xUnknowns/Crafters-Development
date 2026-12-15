package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.managers.StaffManager;
import com.craftersstaff.plugin.utils.CommandPermissions;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.util.StringUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

public class CraftersStaffCommand implements TabExecutor {

    private final ConfigManager configManager;
    private final StaffManager staffManager;
    private final Consumer<CommandSender> commandNameChangeNotifier;
    private final String version;

    public CraftersStaffCommand(ConfigManager configManager, StaffManager staffManager, Consumer<CommandSender> commandNameChangeNotifier, String version) {
        this.configManager = configManager;
        this.staffManager = staffManager;
        this.commandNameChangeNotifier = commandNameChangeNotifier;
        this.version = version;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!CommandPermissions.has(sender, "craftersstaff.help", "craftersstaff.use")) {
            sender.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        if (args.length == 0 || args[0].equalsIgnoreCase("help")) {
            sendHelp(sender);
            return true;
        }
        
        if (args[0].equalsIgnoreCase("reload")) {
            if (!CommandPermissions.has(sender, "craftersstaff.admin")) {
                sender.sendMessage(configManager.getMessage("general.no-permission"));
                return true;
            }
            configManager.getConfig("config").options().copyDefaults(true);
            configManager.loadConfigs();
            configManager.updateConfigs();
            staffManager.reload();
            if (commandNameChangeNotifier != null) {
                commandNameChangeNotifier.accept(sender);
            }
            sender.sendMessage(configManager.getMessage("general.reload-success"));
            return true;
        }

        sendHelp(sender);
        return true;
    }

    private void sendHelp(CommandSender sender) {
        String header = configManager.getMessage("help.header");
        String title = configManager.getMessage("help.title").replace("%craftersstaff_version%", version);
        String footer = configManager.getMessage("help.footer");
        
        sender.sendMessage(header);
        sender.sendMessage(title);
        sender.sendMessage("");
        sendHelpLine(sender, "/staff",                         "help.staff");
        sendHelpLine(sender, "/stafflist",                     "help.stafflist");
        sendHelpLine(sender, "/staffchat",                     "help.staffchat");
        sendHelpLine(sender, "/freezerchat",                   "help.freezerchat");
        sendHelpLine(sender, "/freeze <player>",               "help.freeze");
        sendHelpLine(sender, "/unfreeze <player>",             "help.unfreeze");
        sendHelpLine(sender, "/vanish",                        "help.vanish");
        sendHelpLine(sender, "/inspect <player>",              "help.inspect");
        sendHelpLine(sender, "/invsee <player>",               "help.invsee");
        sendHelpLine(sender, "/note <list|add|remove>",        "help.note");
        sendHelpLine(sender, "/report <player> <reason>",      "help.report");
        sendHelpLine(sender, "/clearchat",                     "help.clearchat");
        sendHelpLine(sender, "/craftersstaff reload",          "help.reload");
        sender.sendMessage("");
        sender.sendMessage(footer);
    }
    
    private void sendHelpLine(CommandSender sender, String cmd, String descKey) {
        String desc = configManager.getMessage(descKey);
        sender.sendMessage(
            com.craftersstaff.plugin.utils.ColorUtils.translate(
                "<#f5b841>" + cmd + " <gray>»</gray> <white>" + desc + "</white>"));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> completions = new ArrayList<>();
        if (args.length == 1) {
            List<String> subCommands = new ArrayList<>();
            if (CommandPermissions.has(sender, "craftersstaff.help", "craftersstaff.use")) {
                subCommands.add("help");
            }
            if (CommandPermissions.has(sender, "craftersstaff.admin")) {
                subCommands.add("reload");
            }
            StringUtil.copyPartialMatches(args[0], subCommands, completions);
        }
        Collections.sort(completions);
        return completions;
    }
}
