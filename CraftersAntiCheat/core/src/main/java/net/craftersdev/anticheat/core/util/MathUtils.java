package net.craftersdev.anticheat.core.util;

import java.util.Collection;

public final class MathUtils {

    private MathUtils() {
    }

    public static double stddev(Collection<? extends Number> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        int n = values.size();
        double sum = 0.0;
        for (Number num : values) {
            sum += num.doubleValue();
        }
        double mean = sum / n;
        double squaredDiffSum = 0.0;
        for (Number num : values) {
            double diff = num.doubleValue() - mean;
            squaredDiffSum += diff * diff;
        }
        return Math.sqrt(squaredDiffSum / n);
    }

    public static double clamp(double val, double min, double max) {
        return Math.max(min, Math.min(max, val));
    }

    public static float clamp(float val, float min, float max) {
        return Math.max(min, Math.min(max, val));
    }

    public static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    public static double lerp(double a, double b, double t) {
        return a + (b - a) * clamp(t, 0.0, 1.0);
    }

    public static double average(Collection<? extends Number> values) {
        if (values == null || values.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (Number num : values) {
            sum += num.doubleValue();
        }
        return sum / values.size();
    }

    public static long millisToNanos(long ms) {
        return ms * 1_000_000L;
    }

    public static long nanosToMillis(long ns) {
        return ns / 1_000_000L;
    }
}
