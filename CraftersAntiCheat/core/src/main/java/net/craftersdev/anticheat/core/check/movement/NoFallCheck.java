package net.craftersdev.anticheat.core.check.movement;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.data.PlayerData;

import java.util.Map;

@CheckInfo(
        name = "NoFall",
        category = CheckCategory.MOVEMENT,
        description = "Detects clients faking ground state to avoid fall damage"
)
public class NoFallCheck extends AbstractCheck {

    public NoFallCheck() {
        this.decayPerSecond = 1.0;
        this.threshold = 5.0;
    }

    public void checkNoFall(PlayerData data, double fallDistanceReported,
                             boolean clientOnGround, int blocksBelowAir) {
        if (!enabled) {
            return;
        }

        if (fallDistanceReported > 3.0 && clientOnGround && blocksBelowAir >= 2) {
            addViolation(data, 2.0, Severity.HIGH,
                    Map.of("fallDist", fallDistanceReported, "airBelow", blocksBelowAir));
        }
    }

    @Override
    public void onTick(IPlayerData data) {
    }
}
