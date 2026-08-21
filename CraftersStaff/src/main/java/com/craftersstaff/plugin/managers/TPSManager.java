package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.ConfigManager;
import com.craftersstaff.plugin.utils.EnvironmentType;
import org.bukkit.Bukkit;

import org.bukkit.scheduler.BukkitRunnable;

import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
public class TPSManager {

    private final CraftersStaffPlugin plugin;
    private BukkitRunnable task;

    @Inject
    public TPSManager(CraftersStaffPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        startMonitoring(configManager);
    }

    private void startMonitoring(ConfigManager configManager) {
        if (!configManager.getConfig("config").getBoolean("features.tps-alerts.enabled")) {
            return;
        }

        long interval = configManager.getConfig("config").getLong("features.tps-alerts.check-interval", 60L) * 20L;
        double threshold = configManager.getConfig("config").getDouble("features.tps-alerts.threshold", 18.0);
        boolean staffOnly = configManager.getConfig("config").getBoolean("features.tps-alerts.alert-staff", true);

        task = new BukkitRunnable() {
            @Override
            public void run() {
                double[] tps = getCurrentTPS();
                double currentTps = tps[0];

                if (currentTps < threshold) {
                    boolean proxyActive = plugin.getEnvironmentType() == EnvironmentType.PROXY;
                    String configServerName = configManager.getConfig("config").getString("settings.server-name", Bukkit.getServer().getName());
                    String serverName = configServerName != null && !configServerName.isEmpty() ? configServerName : Bukkit.getServer().getName();

                    String message = configManager.getMessage("alerts.tps.alert");
                    String defaultLocal = "&c[TPS] Server is lagging: &e%tps% &cTPS";
                    String defaultProxy = "&e[%server%] &c[TPS] Server is lagging: &e%tps% &cTPS";

                    if (message.startsWith("§cMessage not found")) {
                        message = proxyActive ? defaultProxy : defaultLocal;
                        message = message.replace("&", "§");
                    }

                    message = message
                            .replace("%tps%", String.format("%.2f", currentTps))
                            .replace("%server%", serverName);

                    if (staffOnly) {
                        plugin.broadcastStaffMessage("craftersstaff.use", message, false);
                        if (plugin.getStaffNetworkMessageListener() != null) {
                            plugin.getStaffNetworkMessageListener().sendStaffBroadcast("craftersstaff.use", message, false);
                        }
                    } else {
                        Bukkit.broadcastMessage(message);
                    }
                }
            }
        };

        task.runTaskTimer(plugin, interval, interval);
    }

    public double[] getCurrentTPS() {
        try {
            java.lang.reflect.Method m = Bukkit.class.getMethod("getTPS");
            Object result = m.invoke(null);
            if (result instanceof double[]) {
                return (double[]) result;
            }
        } catch (Throwable ignored) {}
        return new double[] {20.0, 20.0, 20.0};
    }
 
    public void stopMonitoring() {
        if (task != null && !task.isCancelled()) {
            task.cancel();
        }
    }
}
