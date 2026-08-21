package com.craftersstaff.plugin.tasks;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.managers.AlertManager;
import org.bukkit.scheduler.BukkitRunnable;

public class LagTask extends BukkitRunnable {

    private final CraftersStaffPlugin plugin;
    private final AlertManager alertManager;

    public LagTask(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.alertManager = plugin.getAlertManager();
    }

    @Override
    public void run() {
        if (!plugin.getConfigManager().getConfig("config").getBoolean("features.alerts.lag.enabled")) return;

        double tps = plugin.getTPSManager().getCurrentTPS()[0];
        double minTps = plugin.getConfigManager().getConfig("config").getDouble("features.alerts.lag.min-tps", 18.0);

        if (tps < minTps) {
            alertManager.sendLagAlert(tps);
        }
    }
}
