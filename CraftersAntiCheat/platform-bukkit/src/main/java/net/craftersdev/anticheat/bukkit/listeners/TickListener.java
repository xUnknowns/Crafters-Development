package net.craftersdev.anticheat.bukkit.listeners;

import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import net.craftersdev.anticheat.core.lag.LagCompensation;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

public class TickListener {

    private final CraftersAntiCheatCore core;
    private final double[] tpsWindow;
    private final double[] msptWindow;
    private int windowIndex;

    public TickListener(CraftersAntiCheatCore core) {
        this.core = core;
        this.tpsWindow = new double[100];
        this.msptWindow = new double[100];
        this.windowIndex = 0;
        for (int i = 0; i < 100; i++) {
            tpsWindow[i] = 20.0;
            msptWindow[i] = 50.0;
        }
    }

    public void updateMetrics(double currentTps, double currentMspt) {
        int idx = windowIndex % 100;
        tpsWindow[idx] = currentTps;
        msptWindow[idx] = currentMspt;
        windowIndex++;

        double avgTps = average(tpsWindow);
        double avgMspt = average(msptWindow);

        LagCompensation lagComp = core.getLagCompensation();
        lagComp.setTps(avgTps);
        lagComp.setMspt(avgMspt);
    }

    private double average(double[] arr) {
        double sum = 0.0;
        for (double v : arr) {
            sum += v;
        }
        return sum / arr.length;
    }

    public static void registerSafe(Plugin plugin, CraftersAntiCheatCore core) {
        TickListener listener = new TickListener(core);
        try {
            Class.forName("io.papermc.paper.event.server.ServerTickEndEvent");
            PaperTickAdapter.register(plugin, listener);
        } catch (ClassNotFoundException e) {
            Bukkit.getScheduler().scheduleSyncRepeatingTask(plugin, () -> {
                double tps;
                double mspt;
                try {
                    tps = Bukkit.getServer().getTPS()[0];
                } catch (Throwable t) {
                    tps = 20.0;
                }
                try {
                    mspt = Bukkit.getServer().getAverageTickTime();
                } catch (Throwable t) {
                    mspt = 50.0;
                }
                listener.updateMetrics(tps, mspt);
            }, 1L, 1L);
        }
    }
}
