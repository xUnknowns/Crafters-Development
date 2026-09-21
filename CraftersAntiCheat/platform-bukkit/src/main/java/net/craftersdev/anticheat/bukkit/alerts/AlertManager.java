package net.craftersdev.anticheat.bukkit.alerts;

import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.api.event.PlayerFlagEvent;
import net.craftersdev.anticheat.bukkit.config.ConfigManager;
import net.craftersdev.anticheat.bukkit.config.Messages;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class AlertManager {

    private final Plugin plugin;
    private final ConfigManager configManager;
    private final Set<UUID> alertsDisabledPlayers;
    private final Map<UUID, Map<String, Long>> lastAlertTimeByCheckByPlayer;

    public AlertManager(Plugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        this.alertsDisabledPlayers = new HashSet<>();
        this.lastAlertTimeByCheckByPlayer = new HashMap<>();
    }

    public void broadcastFlag(PlayerFlagEvent event) {
        if (event.isCancelled()) {
            return;
        }
        if (!configManager.isAlertsEnabled()) {
            return;
        }

        Player player = event.getPlayer();
        IPlayerData data = event.getData();
        String check = event.getCheck();
        String category = event.getCategory().name();
        String severity = event.getSeverity().name();
        String level = String.format("%.2f", event.getViolationLevel());
        String trustScore = String.format("%.1f", data.getTrustScore());
        String detailsSummary = Messages.formatDetailsSummary(event.getDetails());
        String playerName = player.getName();

        String consoleMessage = Messages.format("alerts.format",
                "{player}", playerName,
                "{check}", check,
                "{category}", category,
                "{severity}", severity,
                "{level}", level,
                "{trust_score}", trustScore,
                "{ping}", String.valueOf(data.getPing()),
                "{details_summary}", detailsSummary
        );
        plugin.getLogger().info(consoleMessage);

        UUID playerUuid = player.getUniqueId();
        Map<String, Long> lastByCheck = lastAlertTimeByCheckByPlayer.computeIfAbsent(
                playerUuid, k -> new HashMap<>()
        );
        long now = System.currentTimeMillis();
        long antiFloodMs = (long) configManager.getAlertsAntiFloodSeconds() * 1000L;
        Long lastTime = lastByCheck.get(check);
        if (lastTime != null && (now - lastTime) < antiFloodMs) {
            return;
        }
        lastByCheck.put(check, now);

        String permission = configManager.getAlertsPermission();
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (alertsDisabledPlayers.contains(online.getUniqueId())) {
                continue;
            }
            if (!online.hasPermission(permission)) {
                continue;
            }
            String playerMessage = Messages.format("alerts.format",
                    "{player}", playerName,
                    "{check}", check,
                    "{category}", category,
                    "{severity}", severity,
                    "{level}", level,
                    "{trust_score}", trustScore,
                    "{ping}", String.valueOf(data.getPing()),
                    "{details_summary}", detailsSummary
            );
            online.sendMessage(playerMessage);
        }
    }

    public void toggleAlerts(Player player) {
        UUID uuid = player.getUniqueId();
        if (alertsDisabledPlayers.contains(uuid)) {
            alertsDisabledPlayers.remove(uuid);
            player.sendMessage(Messages.get("alerts.toggled_on"));
        } else {
            alertsDisabledPlayers.add(uuid);
            player.sendMessage(Messages.get("alerts.toggled_off"));
        }
    }

    public boolean hasAlertsEnabled(Player player) {
        return !alertsDisabledPlayers.contains(player.getUniqueId());
    }

    public void clearPlayer(UUID uuid) {
        alertsDisabledPlayers.remove(uuid);
        lastAlertTimeByCheckByPlayer.remove(uuid);
    }

    public void clearAll() {
        alertsDisabledPlayers.clear();
        lastAlertTimeByCheckByPlayer.clear();
    }
}
