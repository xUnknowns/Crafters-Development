package net.craftersdev.anticheat.core.check.movement;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.data.PlayerData;

import java.util.Map;

@CheckInfo(
        name = "Fly",
        category = CheckCategory.MOVEMENT,
        description = "Detects sustained airborne motion without valid cause"
)
public class FlyCheck extends AbstractCheck {

    public FlyCheck() {
        this.decayPerSecond = 0.5;
        this.threshold = 8.0;
    }

    public void checkAirTime(PlayerData data, int consecutiveAirTicks,
                              boolean hasBlockBelowWithin3blocks, boolean isFlyingAllowed,
                              boolean isInVehicle, boolean hasElytra) {
        if (!enabled || isFlyingAllowed || isInVehicle || hasElytra) {
            return;
        }

        if (consecutiveAirTicks > 20 && !hasBlockBelowWithin3blocks) {
            double amount = consecutiveAirTicks / 20.0;
            Severity severity;
            if (consecutiveAirTicks > 100) {
                severity = Severity.HIGH;
            } else if (consecutiveAirTicks > 60) {
                severity = Severity.MEDIUM;
            } else {
                severity = Severity.LOW;
            }
            addViolation(data, amount, severity,
                    Map.of("airTicks", consecutiveAirTicks, "blockBelow", hasBlockBelowWithin3blocks));
        }
    }

    @Override
    public void onTick(IPlayerData data) {
    }
}
