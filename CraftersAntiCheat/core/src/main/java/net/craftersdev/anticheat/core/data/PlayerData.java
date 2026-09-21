package net.craftersdev.anticheat.core.data;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.api.data.ViolationBufferEntry;
import net.craftersdev.anticheat.core.trust.TrustScoreManager;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

public class PlayerData implements IPlayerData {

    private final UUID uuid;
    private final String name;
    private volatile double trustScore;
    private final EnumMap<CheckCategory, AtomicInteger> violationsByCategory;
    private final AtomicInteger totalViolations;
    volatile int ping;
    private volatile ViolationBufferEntry lastFlag;
    volatile long lastFlagTime;

    public PlayerData(UUID uuid, String name) {
        this.uuid = uuid;
        this.name = name;
        this.trustScore = TrustScoreManager.MAX_SCORE;
        this.violationsByCategory = new EnumMap<>(CheckCategory.class);
        for (CheckCategory cat : CheckCategory.values()) {
            this.violationsByCategory.put(cat, new AtomicInteger(0));
        }
        this.totalViolations = new AtomicInteger(0);
        this.ping = 0;
        this.lastFlag = null;
        this.lastFlagTime = 0L;
    }

    @Override
    public UUID getUuid() {
        return uuid;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public double getTrustScore() {
        return trustScore;
    }

    @Override
    public void setTrustScore(double score) {
        this.trustScore = score;
    }

    @Override
    public int getTotalViolations() {
        return totalViolations.get();
    }

    @Override
    public Map<CheckCategory, Integer> getViolationsByCategory() {
        Map<CheckCategory, Integer> result = new java.util.EnumMap<>(CheckCategory.class);
        for (Map.Entry<CheckCategory, AtomicInteger> e : violationsByCategory.entrySet()) {
            result.put(e.getKey(), e.getValue().get());
        }
        return result;
    }

    @Override
    public int getPing() {
        return ping;
    }

    @Override
    public void setPing(int ping) {
        this.ping = ping;
    }

    @Override
    public ViolationBufferEntry getLastFlag() {
        return lastFlag;
    }

    @Override
    public long getLastFlagTime() {
        return lastFlagTime;
    }

    @Override
    public String getLastFlagCheck() {
        return lastFlag != null ? lastFlag.checkName() : "";
    }

    @Override
    public void flag(String checkName, CheckCategory category, double violationLevel,
                     double trustImpact, Severity severity, Map<String, Object> details) {
        violationsByCategory.computeIfAbsent(category, k -> new AtomicInteger(0)).incrementAndGet();
        totalViolations.incrementAndGet();
        long now = System.currentTimeMillis();
        ViolationBufferEntry entry = new ViolationBufferEntry(
                checkName, category, severity, violationLevel, now, details
        );
        this.lastFlag = entry;
        this.lastFlagTime = now;
        double newScore = trustScore - trustImpact;
        this.trustScore = Math.max(TrustScoreManager.MIN_SCORE, newScore);
    }

    @Override
    public void resetViolations() {
        for (AtomicInteger count : violationsByCategory.values()) {
            count.set(0);
        }
        totalViolations.set(0);
        this.trustScore = TrustScoreManager.MAX_SCORE;
    }
}
