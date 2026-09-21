package net.craftersdev.anticheat.core.lag;

import java.util.concurrent.atomic.AtomicReference;

public class LagCompensation {

    private static final double DEFAULT_TPS = 20.0;
    private static final double DEFAULT_MSPT = 50.0;

    private static final double HEALTHY_MIN_TPS = 18.0;
    private static final double HEALTHY_MAX_MSPT = 70.0;

    private final AtomicReference<Double> tpsRef = new AtomicReference<>(DEFAULT_TPS);
    private final AtomicReference<Double> msptRef = new AtomicReference<>(DEFAULT_MSPT);

    public void setTps(double tps) {
        tpsRef.set(tps);
    }

    public void setMspt(double mspt) {
        msptRef.set(mspt);
    }

    public double getTps() {
        return tpsRef.get();
    }

    public double getMspt() {
        return msptRef.get();
    }

    public boolean isServerHealthy() {
        return getTps() >= HEALTHY_MIN_TPS && getMspt() <= HEALTHY_MAX_MSPT;
    }

    public double latencyMultiplier(int pingMs) {
        if (pingMs <= 50) {
            return 1.0;
        } else if (pingMs <= 100) {
            return 1.1;
        } else if (pingMs <= 200) {
            return 1.25;
        } else {
            return 1.5;
        }
    }
}
