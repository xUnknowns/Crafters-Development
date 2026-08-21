package com.craftersstaff.plugin.listeners;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ColorUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class MiningListener implements Listener {

    private final CraftersStaffPlugin plugin;
    private final Map<UUID, Map<Material, Integer>> miningCounts = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastReset = new ConcurrentHashMap<>();
    
    // Cached values to prevent lag
    private Set<Material> watchedBlocks = EnumSet.noneOf(Material.class);
    private boolean enabled = true;
    private boolean alertStaff = true;
    private int checkIntervalMs = 60000;
    private int threshold = 10;
    private long lastConfigLoad = 0;

    public MiningListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        loadCache();
    }
    
    private void loadCache() {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        enabled = config.getBoolean("features.mining-alerts.enabled", true);
        alertStaff = config.getBoolean("features.mining-alerts.alert-staff", true);
        checkIntervalMs = config.getInt("features.mining-alerts.check-interval", 60) * 1000;
        threshold = config.getInt("features.mining-alerts.threshold", 10);
        
        watchedBlocks.clear();
        for (String matStr : config.getStringList("features.mining-alerts.watched-blocks")) {
            try {
                watchedBlocks.add(Material.valueOf(matStr.toUpperCase()));
            } catch (IllegalArgumentException ignored) {}
        }
        lastConfigLoad = System.currentTimeMillis();
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        // Refresh cache every 30 seconds to catch config reloads without needing an explicit call
        if (System.currentTimeMillis() - lastConfigLoad > 30000) {
            loadCache();
        }
        
        if (!enabled) return;

        Player player = event.getPlayer();
        if (player.hasPermission("craftersstaff.alerts.bypass") || player.getGameMode() == org.bukkit.GameMode.CREATIVE) return;

        Material blockType = event.getBlock().getType();
        if (!watchedBlocks.contains(blockType)) return;

        UUID uuid = player.getUniqueId();
        long now = System.currentTimeMillis();

        if (now - lastReset.getOrDefault(uuid, 0L) > checkIntervalMs) {
            miningCounts.remove(uuid);
            lastReset.put(uuid, now);
        }

        miningCounts.putIfAbsent(uuid, new ConcurrentHashMap<>());
        Map<Material, Integer> playerCounts = miningCounts.get(uuid);
        int currentCount = playerCounts.getOrDefault(blockType, 0) + 1;
        playerCounts.put(blockType, currentCount);

        if (currentCount >= threshold) {
             sendAlert(player, blockType, currentCount);
             // Alert every 5 blocks after threshold to prevent spam
             if (currentCount > threshold && (currentCount - threshold) % 5 != 0) return; 
        }
    }

    private void sendAlert(Player miner, Material block, int count) {
        String serverName = plugin.getConfigManager().getConfig("config").getString("settings.server-name", Bukkit.getServer().getName());
        boolean proxyActive = plugin.getConfigManager().getConfig("config").getBoolean("proxy.enabled", false);
        
        String key = proxyActive ? "alerts.mining.alert-proxy" : "alerts.mining.alert-local";
        String message = plugin.getConfigManager().getMessage(key);
        
        if (message == null || message.startsWith("Message not found")) {
            message = proxyActive 
                ? "<#ff5555><b>[X-Ray]</b> <gray>[%server%] <white>%player_name%</white> mining <#f5b841>%block%</#f5b841> (x%amount%)</gray>"
                : "<#ff5555><b>[X-Ray]</b> <gray><white>%player_name%</white> mining <#f5b841>%block%</#f5b841> (x%amount%)</gray>";
        }

        message = message
                .replace("%server%", serverName)
                .replace("%player_name%", miner.getName())
                .replace("%player_name%", miner.getName())
                .replace("%block%", block.name())
                .replace("%amount%", String.valueOf(count));

        // Use new PAPI-enabled formatColors
        String formattedMessage = com.craftersstaff.utils.MessageUtils.formatColors(miner, message);

        if (alertStaff) {
            plugin.broadcastStaffMessage("craftersstaff.alerts.view", formattedMessage, false);
            if (plugin.getStaffNetworkMessageListener() != null) {
                plugin.getStaffNetworkMessageListener().sendStaffBroadcast("craftersstaff.alerts.view", formattedMessage, false);
            }
        }

        sendWebhook(miner, block, count);
    }

    private void sendWebhook(Player miner, Material block, int count) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        String globalUrl = config.getString("features.discord-webhook.url");
        String specificUrl = config.getString("features.discord-webhook.urls.mining");
        String url = (specificUrl != null && !specificUrl.isEmpty()) ? specificUrl : globalUrl;
        
        if (url == null || url.equalsIgnoreCase("none") || url.isEmpty()) return;
        if (!config.getBoolean("features.discord-webhook.events.mining", true)) return;

        boolean useEmbed = config.getBoolean("features.discord-webhook.use-embed", true);
        int color = config.getInt("features.discord-webhook.embed-color", 16711680);
        
        String title = config.getString("features.discord-webhook.messages.mining.title", "Mining Alert");
        String description = config.getString("features.discord-webhook.messages.mining.description", "**%player_name%** mining **%block%** (Count: **%amount%**)")
            .replace("%player_name%", miner.getName())
            .replace("%player_name%", miner.getName())
            .replace("%block%", block.name())
            .replace("%amount%", String.valueOf(count));
            
        String content = config.getString("features.discord-webhook.messages.mining.content", "Mining Alert: **%player_name%** - **%block%** - **%amount%**")
            .replace("%player_name%", miner.getName())
            .replace("%player_name%", miner.getName())
            .replace("%block%", block.name())
            .replace("%amount%", String.valueOf(count));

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
                com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Failed to send mining webhook: " + e.getMessage());
            }
        });
    }
}

