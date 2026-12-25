package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.gate.RustAuthRepository;
import dev.xunknown.crafterslogin.managers.MessageManager;
import net.md_5.bungee.api.chat.ClickEvent;
import net.md_5.bungee.api.chat.ComponentBuilder;
import net.md_5.bungee.api.chat.HoverEvent;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.sql.SQLException;

/**
 * Displays the server's permanent 8-character CraftersSentinel Server ID stored in the database.
 */
public final class ServerIdCommand implements CommandExecutor {

    private static final String PERMISSION = "crafterslogin.admin.serverid";

    private final CraftersLogin plugin;

    public ServerIdCommand(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        return execute(sender);
    }

    public boolean execute(CommandSender sender) {
        MessageManager messages = plugin.getMessageManager();
        if (!sender.isOp() && !sender.hasPermission(PERMISSION)) {
            sender.sendMessage(messages.getMessage("admin.no-permission"));
            return true;
        }

        RustAuthRepository repo = plugin.getRustAuthRepository();
        if (repo == null) {
            sender.sendMessage(messages.getMessage("admin.serverid.unavailable"));
            return true;
        }

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            String resolvedId;
            try {
                resolvedId = repo.getOrCreateServerId();
            } catch (SQLException ex) {
                Bukkit.getScheduler().runTask(plugin, () ->
                        sender.sendMessage(messages.getMessage("admin.serverid.unavailable")));
                return;
            }

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (sender instanceof Player player) {
                    player.sendMessage(messages.getMessageNoPrefix("admin.serverid.player-header"));
                    TextComponent clickable = new TextComponent(
                            messages.getMessage("admin.serverid.player-value", "server_id", resolvedId));
                    clickable.setClickEvent(new ClickEvent(ClickEvent.Action.COPY_TO_CLIPBOARD, resolvedId));
                    clickable.setHoverEvent(new HoverEvent(
                            HoverEvent.Action.SHOW_TEXT,
                            new ComponentBuilder(messages.getMessageNoPrefix(
                                    "admin.serverid.player-hover", "server_id", resolvedId)).create()));
                    player.spigot().sendMessage(clickable);
                    player.sendMessage(messages.getMessageNoPrefix("admin.serverid.player-footer"));
                } else {
                    sender.sendMessage(messages.getMessage("admin.serverid.console", "server_id", resolvedId));
                }
            });
        });

        return true;
    }
}
