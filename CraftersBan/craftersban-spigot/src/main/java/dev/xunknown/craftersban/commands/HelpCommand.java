package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;


import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;

public class HelpCommand implements CommandExecutor {

    private final MessageManager messageManager;

    
    @Inject
    public HelpCommand(CraftersBan plugin) {
        this.messageManager = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.help")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        messageManager.sendComponent(sender, "help.header");
        messageManager.sendComponent(sender, "help.description");

        messageManager.sendComponent(sender, "help.sections.punishment");
        messageManager.sendComponent(sender, "help.commands.ban");
        messageManager.sendComponent(sender, "help.commands.ipban");
        messageManager.sendComponent(sender, "help.commands.mute");
        messageManager.sendComponent(sender, "help.commands.ipmute");
        messageManager.sendComponent(sender, "help.commands.kick");
        messageManager.sendComponent(sender, "help.commands.warn");
        sender.sendMessage("");

        messageManager.sendComponent(sender, "help.sections.unpunishment");
        messageManager.sendComponent(sender, "help.commands.unban");
        messageManager.sendComponent(sender, "help.commands.unmute");
        messageManager.sendComponent(sender, "help.commands.unwarn");
        sender.sendMessage("");

        messageManager.sendComponent(sender, "help.sections.info");
        messageManager.sendComponent(sender, "help.commands.checkban");
        messageManager.sendComponent(sender, "help.commands.checkmute");
        messageManager.sendComponent(sender, "help.commands.checkwarn");
        messageManager.sendComponent(sender, "help.commands.history");
        messageManager.sendComponent(sender, "help.commands.alts");
        messageManager.sendComponent(sender, "help.commands.geoip");
        sender.sendMessage("");

        messageManager.sendComponent(sender, "help.sections.list");
        messageManager.sendComponent(sender, "help.commands.banlist");
        messageManager.sendComponent(sender, "help.commands.mutelist");
        messageManager.sendComponent(sender, "help.commands.warnlist");
        sender.sendMessage("");

        messageManager.sendComponent(sender, "help.sections.admin");
        messageManager.sendComponent(sender, "help.commands.craftersban-help");
        messageManager.sendComponent(sender, "help.commands.clearhistory");
        messageManager.sendComponent(sender, "help.commands.lockdown");
        messageManager.sendComponent(sender, "help.commands.reload");
        messageManager.sendComponent(sender, "help.commands.import");
        messageManager.sendComponent(sender, "help.commands.reset-database");
        sender.sendMessage("");

        messageManager.sendComponent(sender, "help.sections.time");
        messageManager.sendComponent(sender, "help.time.formats");
        messageManager.sendComponent(sender, "help.time.units");
        sender.sendMessage("");

        messageManager.sendComponent(sender, "help.sections.permissions");
        messageManager.sendComponent(sender, "help.permissions.admin");
        messageManager.sendComponent(sender, "help.permissions.ban");
        messageManager.sendComponent(sender, "help.permissions.mute");
        messageManager.sendComponent(sender, "help.permissions.kick");
        messageManager.sendComponent(sender, "help.permissions.notify");
        messageManager.sendComponent(sender, "help.permissions.help");
        return true;
    }
}

