package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;

public class LastUuidCommand implements CommandExecutor {

    private final MessageManager messageManager;

    
    @Inject
    public LastUuidCommand(CraftersBan plugin) {
        this.messageManager = plugin.getMessageManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("craftersban.lastuuid")) {
            sender.sendMessage(messageManager.getMessage("errors.no-permission"));
            return true;
        }

        if (args.length < 1) {
            sender.sendMessage(messageManager.get("errors.usage-lastuuid"));
            return true;
        }

        String targetName = args[0];
        sender.sendMessage(messageManager.get("lastuuid.info", "%craftersban_player%", targetName));
        return true;
    }
}

