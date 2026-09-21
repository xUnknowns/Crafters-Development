package net.craftersdev.anticheat.core.check.combat;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.buffer.CircularArray;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.data.PlayerData;
import net.craftersdev.anticheat.core.util.MathUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@CheckInfo(
        name = "KillAura",
        category = CheckCategory.COMBAT,
        description = "Detects multi-target or inhuman attack patterns"
)
public class KillAuraCheck extends AbstractCheck {

    private final CircularArray<Long> attackTimestamps = new CircularArray<>(20);
    private final CircularArray<UUID> targetHistory = new CircularArray<>(10);

    public KillAuraCheck() {
        this.decayPerSecond = 0.6;
        this.threshold = 7.0;
    }

    public void onAttack(PlayerData data, UUID victim, long timestampNano) {
        if (!enabled) {
            return;
        }

        attackTimestamps.add(timestampNano);
        targetHistory.add(victim);

        long currentMs = MathUtils.nanosToMillis(timestampNano);
        List<Long> timestamps = attackTimestamps.asList();
        List<UUID> targets = targetHistory.asList();

        int recentAttacks = 0;
        Set<UUID> uniqueTargets = new HashSet<>();
        for (int i = 0; i < timestamps.size(); i++) {
            long tsMs = MathUtils.nanosToMillis(timestamps.get(i));
            if (currentMs - tsMs <= 1000L) {
                recentAttacks++;
                if (i < targets.size()) {
                    uniqueTargets.add(targets.get(i));
                }
            }
        }

        if (uniqueTargets.size() >= 3 && recentAttacks >= 3) {
            addViolation(data, 2.5, Severity.HIGH,
                    Map.of("uniqueTargets", uniqueTargets.size(), "attacksInWindow", recentAttacks));
        }

        int cps = recentAttacks;
        if (cps > 18) {
            addViolation(data, 1.5, Severity.MEDIUM,
                    Map.of("cps", cps));
        }

        if (timestamps.size() >= 2) {
            long last = timestamps.get(0);
            long secondLast = timestamps.get(1);
            long deltaNano = last - secondLast;
            long deltaMs = MathUtils.nanosToMillis(deltaNano);
            if (deltaMs < 40L && deltaMs > 0L) {
                addViolation(data, 1.0, Severity.LOW,
                        Map.of("interAttackMs", deltaMs));
            }
        }
    }

    @Override
    public void onTick(IPlayerData data) {
    }
}
