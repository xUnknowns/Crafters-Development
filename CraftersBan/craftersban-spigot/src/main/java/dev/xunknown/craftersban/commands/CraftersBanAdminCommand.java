package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;
import dev.xunknown.craftersban.api.PunishmentRepository;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;
import java.sql.Connection;
import java.sql.Statement;

public class CraftersBanAdminCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final HelpCommand helpCommand;
    private MessageManager messageManager;


    
    @Inject
    public CraftersBanAdminCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.helpCommand = new HelpCommand(plugin);
        this.messageManager = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!canUseHelp(sender)) {
                sender.sendMessage(messageManager.get("errors.no-permission"));
                return true;
            }
            sender.sendMessage(messageManager.get("craftersban.version",
                "%craftersban_version%", plugin.getPluginMeta().getVersion()));
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "help":
                if (!canUseHelp(sender)) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                return helpCommand.onCommand(sender, command, label, new String[0]);

            case "reload":
                if (!sender.hasPermission("craftersban.admin.reload") && !sender.hasPermission("craftersban.admin")) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                plugin.reloadConfig();
                plugin.getLogger().info("Protected players list: "
                    + plugin.getConfigManager().getProtectedPlayersList());
                plugin.getMessageManager().reload();
                plugin.getDiscordManager().reload();
                this.messageManager = plugin.getMessageManager();
                sender.sendMessage(messageManager.get("craftersban.reload"));
                return true;

            case "version":
                if (!canUseHelp(sender)) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                sender.sendMessage(messageManager.get("craftersban.version",
                    "%craftersban_version%", plugin.getPluginMeta().getVersion()));
                return true;

            case "info":
                if (!sender.hasPermission("craftersban.admin.info") && !sender.hasPermission("craftersban.admin")) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                sender.sendMessage(messageManager.get("craftersban.info-header"));
                sender.sendMessage(messageManager.get("craftersban.info-version",
                    "%craftersban_version%", plugin.getPluginMeta().getVersion()));
                sender.sendMessage(messageManager.get("craftersban.info-database",
                    "%craftersban_db_type%", plugin.getConfigManager().getDatabaseType()));
                sender.sendMessage(messageManager.get("craftersban.info-online",
                    "%craftersban_online%", String.valueOf(Bukkit.getOnlinePlayers().size())));
                return true;

            case "import":
                if (!sender.hasPermission("craftersban.admin.import") && !sender.hasPermission("craftersban.admin")) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(messageManager.get("craftersban.import-failed",
                        "%craftersban_reason%", "Usage: /craftersban import <plugin>"));
                    return true;
                }
                sender.sendMessage(messageManager.get("craftersban.import-not-found",
                    "%craftersban_plugin%", args[1]));
                return true;

            case "reset-database":
                if (!sender.hasPermission("craftersban.admin.reset") && !sender.hasPermission("craftersban.admin")) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                if (!(sender instanceof ConsoleCommandSender)) {
                    sender.sendMessage(messageManager.get("craftersban.reset-console-only"));
                    return true;
                }
                if (args.length < 2 || !args[1].equalsIgnoreCase("CONFIRM")) {
                    sender.sendMessage(messageManager.get("craftersban.reset-warning"));
                    sender.sendMessage(messageManager.get("craftersban.reset-confirm"));
                    return true;
                }

                try {
                    plugin.getPunishmentRepository().resetDatabase();
                    sender.sendMessage(messageManager.get("craftersban.reset-done"));
                } catch (Exception e) {
                    sender.sendMessage(messageManager.get("errors.database-error"));
                    plugin.getLogger().severe("Failed to reset database: " + e.getMessage());
                }
                return true;

            default:
                if (!canUseHelp(sender)) {
                    sender.sendMessage(messageManager.get("errors.no-permission"));
                    return true;
                }
                return helpCommand.onCommand(sender, command, label, new String[0]);
        }
    }

    private boolean canUseHelp(CommandSender sender) {
        return sender.hasPermission("craftersban.help") || sender.hasPermission("craftersban.admin");
    }
}

