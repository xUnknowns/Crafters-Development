package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.ConsoleCommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;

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
                messageManager.sendComponent(sender, "errors.no-permission");
                return true;
            }
            messageManager.sendComponent(sender, "craftersban.version",
                "%craftersban_version%", plugin.getPluginMeta().getVersion());
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "help":
                if (!canUseHelp(sender)) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                return helpCommand.onCommand(sender, command, label, new String[0]);

            case "reload":
                if (!sender.hasPermission("craftersban.admin.reload") && !sender.hasPermission("craftersban.admin")) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                plugin.reloadConfig();
                plugin.getLogger().info("Protected players list: "
                    + plugin.getConfigManager().getProtectedPlayersList());
                plugin.getMessageManager().reload();
                plugin.getDiscordManager().reload();
                this.messageManager = plugin.getMessageManager();
                messageManager.sendComponent(sender, "craftersban.reload");
                return true;

            case "version":
                if (!canUseHelp(sender)) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                messageManager.sendComponent(sender, "craftersban.version",
                    "%craftersban_version%", plugin.getPluginMeta().getVersion());
                return true;

            case "info":
                if (!sender.hasPermission("craftersban.admin.info") && !sender.hasPermission("craftersban.admin")) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                messageManager.sendComponent(sender, "craftersban.info-header");
                messageManager.sendComponent(sender, "craftersban.info-version",
                    "%craftersban_version%", plugin.getPluginMeta().getVersion());
                messageManager.sendComponent(sender, "craftersban.info-database",
                    "%craftersban_db_type%", plugin.getConfigManager().getDatabaseType());
                messageManager.sendComponent(sender, "craftersban.info-online",
                    "%craftersban_online%", String.valueOf(Bukkit.getOnlinePlayers().size()));
                return true;

            case "import":
                if (!sender.hasPermission("craftersban.admin.import") && !sender.hasPermission("craftersban.admin")) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                if (args.length < 2) {
                    messageManager.sendComponent(sender, "craftersban.import-failed",
                        "%craftersban_reason%", "Usage: /craftersban import <plugin>");
                    return true;
                }
                messageManager.sendComponent(sender, "craftersban.import-not-found",
                    "%craftersban_plugin%", args[1]);
                return true;

            case "reset-database":
                if (!sender.hasPermission("craftersban.admin.reset") && !sender.hasPermission("craftersban.admin")) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                if (!(sender instanceof ConsoleCommandSender)) {
                    messageManager.sendComponent(sender, "craftersban.reset-console-only");
                    return true;
                }
                if (args.length < 2 || !args[1].equalsIgnoreCase("CONFIRM")) {
                    messageManager.sendComponent(sender, "craftersban.reset-warning");
                    messageManager.sendComponent(sender, "craftersban.reset-confirm");
                    return true;
                }

                try {
                    plugin.getPunishmentRepository().resetDatabase();
                    messageManager.sendComponent(sender, "craftersban.reset-done");
                } catch (Exception e) {
                    messageManager.sendComponent(sender, "errors.database-error");
                    plugin.getLogger().severe("Failed to reset database: " + e.getMessage());
                }
                return true;

            default:
                if (!canUseHelp(sender)) {
                    messageManager.sendComponent(sender, "errors.no-permission");
                    return true;
                }
                return helpCommand.onCommand(sender, command, label, new String[0]);
        }
    }

    private boolean canUseHelp(CommandSender sender) {
        return sender.hasPermission("craftersban.help") || sender.hasPermission("craftersban.admin");
    }
}

