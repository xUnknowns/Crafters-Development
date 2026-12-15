package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.managers.ConfigManager;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.plugin.Plugin;
@SuppressWarnings("deprecation")

public class ClearChatCommand implements CommandExecutor {

    private final Plugin plugin;
    private final ConfigManager configManager;

    public ClearChatCommand(Plugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.clearchat")) {
            sender.sendMessage(configManager.getMessage("general.no-permission"));
            return true;
        }

        // Clear chat by sending empty lines
        for (int i = 0; i < 100; i++) {
            Bukkit.broadcastMessage("");
        }

        String broadcaster = sender.getName();
        String message = configManager.getMessage("commands.clearchat.broadcast")
                .replace("%player_name%", broadcaster);
        
        Bukkit.broadcastMessage(message);
        
        sender.sendMessage(configManager.getMessage("commands.clearchat.success")
                .replace("%player_name%", broadcaster));
                
        // Webhook
        String globalUrl = configManager.getConfig("config").getString("features.discord-webhook.url");
        String specificUrl = configManager.getConfig("config").getString("features.discord-webhook.urls.clearchat");
        String webhookUrl = (specificUrl != null && !specificUrl.isEmpty()) ? specificUrl : globalUrl;

        if (webhookUrl != null && !webhookUrl.equalsIgnoreCase("none") && !webhookUrl.isEmpty()) {
            boolean useEmbed = configManager.getConfig("config").getBoolean("features.discord-webhook.use-embed", true);
            int color = configManager.getConfig("config").getInt("features.discord-webhook.embed-color", 16711680);
            
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    com.craftersstaff.plugin.utils.DiscordWebhook webhook = new com.craftersstaff.plugin.utils.DiscordWebhook(webhookUrl);
                    if (useEmbed) {
                        com.craftersstaff.plugin.utils.DiscordWebhook.EmbedObject embed = new com.craftersstaff.plugin.utils.DiscordWebhook.EmbedObject()
                            .setTitle("Chat Cleared")
                            .setDescription("**" + broadcaster + "** cleared the chat.")
                            .setColor(new java.awt.Color(color));
                        webhook.addEmbed(embed);
                    } else {
                        webhook.setContent("ðŸ§¹ **ClearChat** | Le chat a Ã©tÃ© nettoyÃ© par **" + broadcaster + "**.");
                    }
                    if (configManager.getConfig("config").getBoolean("features.discord-webhook.events.clearchat", true)) {
                        webhook.execute();
                    }
                } catch (java.io.IOException e) {
                    com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Failed to send Discord webhook: " + e.getMessage());
                }
            });
        }

        return true;
    }
}
