package com.craftersstaff.plugin.tasks;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

public class TPSMonitorTask extends BukkitRunnable {

    private final CraftersStaffPlugin plugin;
    private long lastAlert = 0;

    public TPSMonitorTask(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        if (!config.getBoolean("features.tps-alerts.enabled", true)) return;

        double tps = getTPS();
        double threshold = config.getDouble("features.tps-alerts.threshold", 18.0);

        if (tps < threshold) {
            long now = System.currentTimeMillis();
            long cooldown = config.getLong("features.tps-alerts.check-interval", 60) * 1000;

            if (now - lastAlert > cooldown) {
                sendAlert(tps);
                lastAlert = now;
            }
        }
    }

    private double getTPS() {
        try {
            Object server = Bukkit.getServer();
            Object nmsServer = server.getClass().getMethod("getServer").invoke(server);
            java.lang.reflect.Field tpsField = nmsServer.getClass().getField("recentTps");
            double[] tps = (double[]) tpsField.get(nmsServer);
            return tps[0];
        } catch (Throwable t) {
            return 20.0;
        }
    }

    private void sendAlert(double tps) {
        String messageKey = "features.alerts.tps.alert";
        String defaultMsg = "&c[Alert] Low TPS: %craftersstaff_tps%";

        String message = plugin.getConfigManager().getMessage(messageKey);
        if (message == null || message.startsWith("Message not found")) message = defaultMsg;

        message = message.replace("%craftersstaff_tps%", String.format("%.2f", tps));
        String formattedMessage = ColorUtils.translate(message);

        // Send to online staff
        if (plugin.getConfigManager().getConfig("config").getBoolean("features.tps-alerts.alert-staff", true)) {
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (p.hasPermission("craftersstaff.alerts.view")) {
                    p.sendMessage(formattedMessage);
                }
            }
        }

        // Send Webhook
        sendWebhook(tps);
    }

    private void sendWebhook(double tps) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        String globalUrl = config.getString("features.discord-webhook.url");
        String specificUrl = config.getString("features.discord-webhook.urls.tps");
        String url = (specificUrl != null && !specificUrl.isEmpty()) ? specificUrl : globalUrl;
        
        if (url == null || url.equalsIgnoreCase("none") || url.isEmpty()) return;

        boolean useEmbed = config.getBoolean("features.discord-webhook.use-embed", true);
        int color = config.getInt("features.discord-webhook.embed-color", 16711680);
        
        String title = config.getString("features.discord-webhook.messages.tps.title", "Low TPS Alert");
        String description = config.getString("features.discord-webhook.messages.tps.description", "Server TPS dropped to **%craftersstaff_tps%**.")
            .replace("%craftersstaff_tps%", String.format("%.2f", tps));
        String content = config.getString("features.discord-webhook.messages.tps.content", "Low TPS Alert: **%craftersstaff_tps%**")
            .replace("%craftersstaff_tps%", String.format("%.2f", tps));

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                com.craftersstaff.plugin.utils.DiscordWebhook webhook = new com.craftersstaff.plugin.utils.DiscordWebhook(url);
                
                if (useEmbed) {
                    com.craftersstaff.plugin.utils.DiscordWebhook.EmbedObject embed = new com.craftersstaff.plugin.utils.DiscordWebhook.EmbedObject()
                        .setTitle(title)
                        .setDescription(description)
                        .setColor(new java.awt.Color(color));
                    webhook.addEmbed(embed);
                } else {
                    webhook.setContent(content);
                }
                
                webhook.execute();
            } catch (Exception e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Failed to send TPS webhook: " + e.getMessage());
            }
        });
    }
}
