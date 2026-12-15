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
        if (!hasAnyAdminPermission(sender)) {
            messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin");
            return true;
        }

        if (args.length == 0) {
            messageManager.sendComponent(sender, "craftersban.version",
                "%craftersban_version%", plugin.getPluginMeta().getVersion());
            return true;
        }

        switch (args[0].toLowerCase()) {
            case "help":
                if (!hasAdminSubPermission(sender, "craftersban.admin.help")) {
                    messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin.help");
                    return true;
                }
                return helpCommand.onCommand(sender, command, label, new String[0]);

            case "reload":
                if (!hasAdminSubPermission(sender, "craftersban.admin.reload")) {
                    messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin.reload");
                    return true;
                }
                plugin.getConfigManager().reload();
                plugin.getMessageManager().reload();
                plugin.getDiscordManager().reload();
                if (plugin.getBanGate() != null) {
                    plugin.getBanGate().reportTelemetryStatus(
                        plugin.getPluginMeta().getVersion(),
                        true,
                        plugin.getConfigManager().isTelemetryEnabled()
                    );
                    plugin.getBanGate().configureDiscordBot(
                        plugin.getConfigManager().buildDiscordBotConfigJson(),
                        plugin.getConfigManager().getServerName()
                    );
                }
                this.messageManager = plugin.getMessageManager();
                messageManager.sendComponent(sender, "craftersban.reload");
                return true;

            case "version":
                messageManager.sendComponent(sender, "craftersban.version",
                    "%craftersban_version%", plugin.getPluginMeta().getVersion());
                return true;

            case "info":
                if (!hasAdminSubPermission(sender, "craftersban.admin.info")) {
                    messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin.info");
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
                if (!hasAdminSubPermission(sender, "craftersban.admin.import")) {
                    messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin.import");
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
                if (!hasAdminSubPermission(sender, "craftersban.admin.reset")) {
                    messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin.reset");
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
                if (!hasAdminSubPermission(sender, "craftersban.admin.help")) {
                    messageManager.sendComponent(sender, "errors.no-permission", "%craftersban_permission%", "craftersban.admin.help");
                    return true;
                }
                return helpCommand.onCommand(sender, command, label, new String[0]);
        }
    }

    private boolean hasAnyAdminPermission(CommandSender sender) {
        return dev.xunknown.craftersban.utils.CommandPermissions.has(
            sender,
            "craftersban.admin.use",
            "craftersban.admin.help",
            "craftersban.admin.reload",
            "craftersban.admin.info",
            "craftersban.admin.import",
            "craftersban.admin.reset"
        );
    }

    private boolean hasAdminSubPermission(CommandSender sender, String perm) {
        return dev.xunknown.craftersban.utils.CommandPermissions.has(sender, perm);
    }
}

