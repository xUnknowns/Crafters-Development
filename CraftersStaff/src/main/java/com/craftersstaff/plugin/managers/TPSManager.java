package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.scheduler.BukkitRunnable;

import com.google.inject.Inject;
import com.google.inject.Singleton;

/**
 * Samples the server TPS and ships it to the core.
 *
 * <p>The previous build had three alerting paths reading two different config blocks:
 * {@code features.tps-alerts}, {@code features.alerts.lag} and a third task nobody ever registered.
 * A server with both blocks enabled was told about the same lag twice per interval. The threshold,
 * the cooldown and the wording now live in {@code alerts.rs}; this class only chooses how often to
 * look and forwards the sample.</p>
 *
 * <p>{@link #getCurrentTPS()} stays public because the action bar renders the same number.</p>
 */
@Singleton
@SuppressWarnings("deprecation")
public class TPSManager {

    private final CraftersStaffPlugin plugin;
    private final ConfigManager configManager;
    private BukkitRunnable task;

    @Inject
    public TPSManager(CraftersStaffPlugin plugin, ConfigManager configManager) {
        this.plugin = plugin;
        this.configManager = configManager;
        startMonitoring();
    }

    private void startMonitoring() {
        FileConfiguration config = configManager.getConfig("config");
        boolean tpsAlerts = config.getBoolean("features.tps-alerts.enabled", false);
        boolean lagAlerts = config.getBoolean("features.alerts.lag.enabled", false);
        if (!tpsAlerts && !lagAlerts) {
            return;
        }

        // Whichever block is active also decides how often the sample is taken; the core still
        // applies its own dedupe window on top.
        long interval = tpsAlerts
                ? config.getLong("features.tps-alerts.check-interval", 60L)
                : config.getLong("features.alerts.lag.check-interval", 300L);
        long ticks = Math.max(1L, interval) * 20L;

        task = new BukkitRunnable() {
            @Override
            public void run() {
                plugin.getStaffManager().sampleTps(getCurrentTPS()[0]);
            }
        };
        task.runTaskTimer(plugin, ticks, ticks);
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
