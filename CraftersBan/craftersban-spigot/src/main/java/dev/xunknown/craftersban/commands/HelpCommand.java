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
        if (!sender.hasPermission("craftersban.help") && !sender.hasPermission("craftersban.admin")) {
            sender.sendMessage(messageManager.parseComponent(messageManager.get("errors.no-permission")));
            return true;
        }

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.header")));
        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.description")));

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.punishment")));
        sender.sendMessage(messageManager.get("help.commands.ban"));
        sender.sendMessage(messageManager.get("help.commands.ipban"));
        sender.sendMessage(messageManager.get("help.commands.mute"));
        sender.sendMessage(messageManager.get("help.commands.ipmute"));
        sender.sendMessage(messageManager.get("help.commands.kick"));
        sender.sendMessage(messageManager.get("help.commands.warn"));
        sender.sendMessage("");

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.unpunishment")));
        sender.sendMessage(messageManager.get("help.commands.unban"));
        sender.sendMessage(messageManager.get("help.commands.unmute"));
        sender.sendMessage(messageManager.get("help.commands.unwarn"));
        sender.sendMessage("");

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.info")));
        sender.sendMessage(messageManager.get("help.commands.checkban"));
        sender.sendMessage(messageManager.get("help.commands.checkmute"));
        sender.sendMessage(messageManager.get("help.commands.checkwarn"));
        sender.sendMessage(messageManager.get("help.commands.history"));
        sender.sendMessage(messageManager.get("help.commands.alts"));
        sender.sendMessage(messageManager.get("help.commands.geoip"));
        sender.sendMessage("");

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.list")));
        sender.sendMessage(messageManager.get("help.commands.banlist"));
        sender.sendMessage(messageManager.get("help.commands.mutelist"));
        sender.sendMessage(messageManager.get("help.commands.warnlist"));
        sender.sendMessage("");

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.admin")));
        sender.sendMessage(messageManager.get("help.commands.craftersban-help"));
        sender.sendMessage(messageManager.get("help.commands.lockdown"));
        sender.sendMessage(messageManager.get("help.commands.reload"));
        sender.sendMessage(messageManager.get("help.commands.import"));
        sender.sendMessage(messageManager.get("help.commands.reset-database"));
        sender.sendMessage("");

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.time")));
        sender.sendMessage(messageManager.get("help.time.formats"));
        sender.sendMessage(messageManager.get("help.time.units"));
        sender.sendMessage("");

        sender.sendMessage(messageManager.parseComponent(messageManager.get("help.sections.permissions")));
        sender.sendMessage(messageManager.get("help.permissions.admin"));
        sender.sendMessage(messageManager.get("help.permissions.ban"));
        sender.sendMessage(messageManager.get("help.permissions.mute"));
        sender.sendMessage(messageManager.get("help.permissions.kick"));
        sender.sendMessage(messageManager.get("help.permissions.notify"));
        sender.sendMessage(messageManager.get("help.permissions.help"));
        return true;
    }
}

