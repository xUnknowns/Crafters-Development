package net.craftersdev.anticheat.core.check.combat;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.data.PlayerData;
import net.craftersdev.anticheat.core.lag.LagCompensation;

import java.util.Map;

@CheckInfo(
        name = "Reach",
        category = CheckCategory.COMBAT,
        description = "Detects attacks beyond vanilla attack range"
)
public class ReachCheck extends AbstractCheck {

    public ReachCheck() {
        this.decayPerSecond = 0.8;
        this.threshold = 5.0;
    }

    public void checkReach(PlayerData data, double distanceBlocks3D) {
        if (!enabled) {
            return;
        }

        LagCompensation lagComp = net.craftersdev.anticheat.core.CraftersAntiCheatCore.getInstance()
                .getLagCompensation();
        double multiplier = lagComp.latencyMultiplier(data.getPing());

        if (distanceBlocks3D > 3.2 * multiplier) {
            addViolation(data, 2.0, Severity.HIGH,
                    Map.of("reach", distanceBlocks3D, "multiplier", multiplier));
        } else if (distanceBlocks3D > 3.0 * multiplier) {
            addViolation(data, 0.8, Severity.MEDIUM,
                    Map.of("reach", distanceBlocks3D, "multiplier", multiplier));
        }
    }

    @Override
    public void onTick(IPlayerData data) {
    }
}
