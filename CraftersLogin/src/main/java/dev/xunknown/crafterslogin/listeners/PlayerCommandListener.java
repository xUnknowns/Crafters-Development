package dev.xunknown.crafterslogin.listeners;

import com.google.inject.Inject;
import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

import java.util.List;

public class PlayerCommandListener implements Listener {
    private final CraftersLogin plugin;

    @Inject
    public PlayerCommandListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
        // Note: New config path will be restrictions.allowed-commands
        // but we keep a fallback for old config versions while refactoring
        if (!plugin.getConfig().getBoolean("restrictions.block-commands", true) && !plugin.getConfig().contains("restrictions.allowed-commands")) {
            return;
        }

        if (plugin.isPlayerAuthenticated(event.getPlayer())) {
            return;
        }

        String message = event.getMessage().toLowerCase();
        String commandWithArgs = message.substring(1); // Remove the slash
        String rawCommand = commandWithArgs.split(" ")[0];

        // Strip namespace (e.g. "minecraft:me" -> "me")
        String command;
        if (rawCommand.contains(":")) {
            String[] parts = rawCommand.split(":", 2);
            command = "/" + parts[1];
        } else {
            command = "/" + rawCommand;
        }

        List<String> allowedCommands = plugin.getConfig().getStringList("restrictions.allowed-commands");
        // Fallback to defaults if list is empty
        if (allowedCommands.isEmpty()) {
            allowedCommands = java.util.Arrays.asList("/register", "/login", "/l", "/reg", "/changepassword", "/unregister", "/premium", "/offline", "/crafterslogin", "/cl", "/2fa");
        }

        for (String allowed : allowedCommands) {
            if (command.equals(allowed.toLowerCase())) {
                return;
            }
        }

        event.setCancelled(true);
        event.getPlayer().sendMessage(plugin.getMessageManager().getMessage("restrictions.not-authenticated-command"));
    }
}
