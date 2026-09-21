package net.craftersdev.anticheat.core.check.movement;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.data.PlayerData;
import net.craftersdev.anticheat.core.lag.LagCompensation;

import java.util.Map;

@CheckInfo(
        name = "Speed",
        category = CheckCategory.MOVEMENT,
        description = "Detects abnormally high horizontal movement speed"
)
public class SpeedCheck extends AbstractCheck {

    public SpeedCheck() {
        this.decayPerSecond = 0.7;
        this.threshold = 6.0;
    }

    public void checkMovement(PlayerData data, double currentSpeedBlocksPerTick,
                               boolean onGround, boolean isInVehicle, boolean flyingAllowed) {
        if (!enabled || isInVehicle || flyingAllowed) {
            return;
        }

        LagCompensation lagComp = net.craftersdev.anticheat.core.CraftersAntiCheatCore.getInstance()
                .getLagCompensation();
        double multiplier = lagComp.latencyMultiplier(data.getPing());
        double speed = currentSpeedBlocksPerTick;

        if (onGround) {
            if (speed > 0.45 * multiplier) {
                addViolation(data, 1.5, Severity.MEDIUM,
                        Map.of("speed", speed, "multiplier", multiplier, "onGround", true));
            }
        } else {
            if (speed > 0.60 * multiplier) {
                addViolation(data, 1.2, Severity.LOW,
                        Map.of("speed", speed, "multiplier", multiplier, "onGround", false));
            }
        }
    }

    @Override
    public void onTick(IPlayerData data) {
    }
}
