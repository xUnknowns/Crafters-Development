package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.managers.LockdownManager;

public class MuteChatCommand implements CommandExecutor {

    private final MessageManager messageManager;
    private final LockdownManager lockdownManager;

    
    @Inject
    public MuteChatCommand(CraftersBan plugin) {
        this.messageManager = plugin.getMessageManager();
        this.lockdownManager = plugin.getLockdownManager();
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission("craftersban.mutechat") && !sender.hasPermission("craftersban.admin")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        boolean muted = !lockdownManager.isChatMuted();
        lockdownManager.setChatMuted(muted);

        String key = muted ? "mutechat.enabled" : "mutechat.disabled";
        org.bukkit.Bukkit.getServer().broadcast(
            messageManager.getComponent(key, "%craftersban_staff%", sender.getName()));
        return true;
    }
}
