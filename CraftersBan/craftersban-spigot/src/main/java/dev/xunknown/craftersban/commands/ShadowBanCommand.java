package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.UUID;

public class ShadowBanCommand implements CommandExecutor {

    private final CraftersBan plugin;

    
    @Inject
    public ShadowBanCommand(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.shadowban")) {
            plugin.getMessageManager().sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            plugin.getMessageManager().sendComponent(sender, "errors.usage-shadowban");
            return true;
        }

        String targetName = args[0];
        Player target = Bukkit.getPlayer(targetName);
        
        if (target == null) {
            plugin.getMessageManager().sendComponent(sender, "errors.player-not-found", "%craftersban_player%", targetName);
            return true;
        }

        UUID uuid = target.getUniqueId();
        boolean isShadowBanned = plugin.getShadowBanManager().isShadowBanned(uuid);

        if (isShadowBanned) {
            plugin.getShadowBanManager().removeShadowBan(uuid);
            plugin.getMessageManager().sendComponent(sender, "shadowban.removed", "%craftersban_player%", target.getName());
            // We do not broadcast removal or alert the user
        } else {
            plugin.getShadowBanManager().addShadowBan(uuid);
            plugin.getMessageManager().sendComponent(sender, "shadowban.applied", "%craftersban_player%", target.getName());
            // We do not broadcast this to prevent the player from finding out
        }

        return true;
    }
}

