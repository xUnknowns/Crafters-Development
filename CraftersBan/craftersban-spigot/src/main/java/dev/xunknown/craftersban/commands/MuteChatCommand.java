package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;

public class MuteChatCommand implements CommandExecutor {

    private final MessageManager messageManager;

    
    @Inject
    public MuteChatCommand(CraftersBan plugin) {
        this.messageManager = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("craftersban.mutechat")) {
            sender.sendMessage(messageManager.getMessage("errors.no-permission"));
            return true;
        }

        sender.sendMessage(messageManager.getMessage("mutechat.toggled"));
        return true;
    }
}

