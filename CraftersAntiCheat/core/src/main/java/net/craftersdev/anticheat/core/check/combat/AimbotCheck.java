package net.craftersdev.anticheat.core.check.combat;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.buffer.CircularArray;
import net.craftersdev.anticheat.core.check.AbstractCheck;
import net.craftersdev.anticheat.core.data.PlayerData;
import net.craftersdev.anticheat.core.util.MathUtils;

import java.util.List;
import java.util.Map;

@CheckInfo(
        name = "Aimbot",
        category = CheckCategory.COMBAT,
        description = "Detects inhuman rotation precision and snap"
)
public class AimbotCheck extends AbstractCheck {

    private final CircularArray<Float> yawDeltas = new CircularArray<>(20);
    private final CircularArray<Float> pitchDeltas = new CircularArray<>(20);

    public AimbotCheck() {
        this.decayPerSecond = 0.6;
        this.threshold = 7.0;
    }

    public void onRotation(PlayerData data, float yawDelta, float pitchDelta) {
        if (!enabled) {
            return;
        }

        yawDeltas.add(Math.abs(yawDelta));
        pitchDeltas.add(Math.abs(pitchDelta));

        if (yawDelta > 45.0f) {
            addViolation(data, 1.2, Severity.HIGH,
                    Map.of("snapDegrees", yawDelta));
        }
        if (pitchDelta > 45.0f) {
            addViolation(data, 1.2, Severity.HIGH,
                    Map.of("snapDegrees", pitchDelta));
        }

        int yawSize = yawDeltas.size();
        if (yawSize >= 10) {
            List<Float> yawList = yawDeltas.asList();
            double yawStddev = MathUtils.stddev(yawList);
            double yawAvg = MathUtils.average(yawList);

            if (yawStddev < 0.8 && yawAvg > 3.0) {
                addViolation(data, 1.5, Severity.MEDIUM,
                        Map.of("yawStddev", yawStddev, "yawAvgDegrees", yawAvg));
            }

            List<Float> pitchList = pitchDeltas.asList();
            double pitchStddev = MathUtils.stddev(pitchList);
            double pitchAvg = MathUtils.average(pitchList);
            if (pitchStddev < 0.8 && pitchAvg > 3.0) {
                addViolation(data, 1.5, Severity.MEDIUM,
                        Map.of("pitchStddev", pitchStddev, "pitchAvgDegrees", pitchAvg));
            }
        }
    }

    @Override
    public void onTick(IPlayerData data) {
    }
}
