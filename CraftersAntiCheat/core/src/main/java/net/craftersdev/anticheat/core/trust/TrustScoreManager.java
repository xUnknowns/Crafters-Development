package net.craftersdev.anticheat.core.trust;

import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.util.MathUtils;

public class TrustScoreManager {

    public static final double MIN_SCORE = 0.0;
    public static final double MAX_SCORE = 100.0;

    private static final long DEFAULT_RECOVERY_DELAY_MS = 60_000L;
    private static final double DEFAULT_RECOVERY_PER_SECOND = 0.05;

    public double clamp(double score) {
        return MathUtils.clamp(score, MIN_SCORE, MAX_SCORE);
    }

    public void applyRecovery(IPlayerData data, long timeSinceLastFlagMs) {
        applyRecovery(data, timeSinceLastFlagMs, DEFAULT_RECOVERY_PER_SECOND);
    }

    public void applyRecovery(IPlayerData data, long timeSinceLastFlagMs, double recoveryPerSecond) {
        if (timeSinceLastFlagMs < DEFAULT_RECOVERY_DELAY_MS) {
            return;
        }
        long recoverableMs = timeSinceLastFlagMs - DEFAULT_RECOVERY_DELAY_MS;
        double recoverableSeconds = recoverableMs / 1000.0;
        double recoveryAmount = recoverableSeconds * recoveryPerSecond;
        double newScore = data.getTrustScore() + recoveryAmount;
        data.setTrustScore(clamp(newScore));
    }

    public void tickRecoveryForAll(Iterable<? extends IPlayerData> players, long currentTimeMs) {
        for (IPlayerData data : players) {
            long timeSinceLastFlag = currentTimeMs - data.getLastFlagTime();
            if (data.getLastFlagTime() > 0) {
                applyRecovery(data, timeSinceLastFlag);
            } else if (data.getTrustScore() < MAX_SCORE) {
                applyRecovery(data, DEFAULT_RECOVERY_DELAY_MS + 1000L);
            }
        }
    }
}
