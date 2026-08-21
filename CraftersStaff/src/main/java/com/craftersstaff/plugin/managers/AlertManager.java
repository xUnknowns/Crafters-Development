package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.DiscordWebhook;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.configuration.file.FileConfiguration;

import java.awt.Color;
import java.io.IOException;

import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
public class AlertManager {

    private final CraftersStaffPlugin plugin;

    @Inject
    public AlertManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    public void sendMiningAlert(Player player, String material, int amount) {
        // Send to in-game staff
        String messageKey = "features.alerts.mining." + material.toLowerCase();
        // If not found, fallback to diamond (generic) or handle error
        String message = plugin.getConfigManager().getMessage(messageKey);
        if (message == null || message.isEmpty()) {
            // fallback
             message = plugin.getConfigManager().getMessage("alerts.mining.diamond"); 
        }
        
        message = message.replace("%player_name%", player.getName())
                         .replace("%craftersstaff_amount%", String.valueOf(amount));
        
        broadcastToStaff(message);

        // Send to Discord
        sendDiscordAlert("Mining Alert", 
            "**Player:** " + player.getName() + "\n" +
            "**Material:** " + material + "\n" +
            "**Amount (last min):** " + amount, 
            Color.ORANGE);
    }

    public void sendLagAlert(double tps) {
        // Send to in-game staff
        String message = plugin.getConfigManager().getMessage("alerts.lag.low-tps")
                .replace("%craftersstaff_tps%", String.format("%.2f", tps));
        
        broadcastToStaff(message);

        // Send to Discord
        sendDiscordAlert("Lag Alert", 
            "**Server TPS is low!**\n" +
            "**TPS:** " + String.format("%.2f", tps), 
            Color.RED);
    }

    private void broadcastToStaff(String message) {
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("craftersstaff.alerts.view") || online.isOp()) {
                online.sendMessage(message);
            }
        }
    }

    private void sendDiscordAlert(String title, String description, Color color) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        if (!config.getBoolean("discord.enabled")) return;
        
        // Check if specific alert type is enabled
        String alertType = title.toLowerCase().contains("mining") ? "mining" : "lag";
        if (!config.getBoolean("discord.alerts." + alertType, true)) return;

        String webhookUrl = config.getString("discord.webhook-url");
        if (webhookUrl == null || webhookUrl.isEmpty() || webhookUrl.contains("...")) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            DiscordWebhook webhook = new DiscordWebhook(webhookUrl);
            webhook.addEmbed(new DiscordWebhook.EmbedObject()
                    .setTitle(title)
                    .setDescription(description)
                    .setColor(color)
                    .setFooter("CraftersStaff Alert System", null));
            try {
                webhook.execute();
            } catch (IOException e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Failed to send Discord webhook: " + e.getMessage());
            }
        });
    }
}
