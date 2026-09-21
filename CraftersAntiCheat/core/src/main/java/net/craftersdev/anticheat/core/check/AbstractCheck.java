package net.craftersdev.anticheat.core.check;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.CheckInfo;
import net.craftersdev.anticheat.api.check.ICheck;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.util.MathUtils;

import java.util.Map;
import java.util.function.Consumer;

public abstract class AbstractCheck implements ICheck {

    protected double buffer;
    protected double decayPerSecond = 0.5;
    protected double threshold = 5.0;
    protected double maxBuffer = 50.0;
    protected boolean enabled = true;
    protected long lastDecay;

    private final String name;
    private final CheckCategory category;
    private final String description;

    public static volatile Consumer<FlagCallbackData> onFlagCallback;

    protected AbstractCheck() {
        Class<?> currentClass = getClass();
        CheckInfo info = currentClass.getAnnotation(CheckInfo.class);
        if (info == null) {
            throw new IllegalStateException(
                    "Check class " + currentClass.getSimpleName() + " must have @CheckInfo annotation");
        }
        this.name = info.name();
        this.category = info.category();
        this.description = info.description();
        this.buffer = 0.0;
        this.lastDecay = System.currentTimeMillis();
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public CheckCategory getCategory() {
        return category;
    }

    @Override
    public String getDescription() {
        return description;
    }

    @Override
    public boolean isEnabled() {
        return enabled;
    }

    @Override
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    protected void decay() {
        long now = System.currentTimeMillis();
        long elapsed = now - lastDecay;
        if (elapsed <= 0) {
            return;
        }
        double seconds = elapsed / 1000.0;
        double decayAmount = decayPerSecond * seconds;
        buffer = Math.max(0.0, buffer - decayAmount);
        lastDecay = now;
    }

    protected void addViolation(IPlayerData data, double amount, Severity severity, Map<String, Object> details) {
        decay();
        buffer = Math.min(maxBuffer, buffer + amount);
        if (buffer >= threshold) {
            if (canFlag(data)) {
                double trustImpact = computeTrustImpact(severity, amount);
                FlagCallbackData callbackData = new FlagCallbackData(
                        name, category, severity, buffer, trustImpact, details, data
                );
                if (onFlagCallback != null) {
                    onFlagCallback.accept(callbackData);
                } else {
                    data.flag(name, category, buffer, trustImpact, severity, details);
                }
            }
            buffer = buffer * 0.5;
        }
    }

    public record FlagCallbackData(
            String checkName,
            CheckCategory category,
            Severity severity,
            double level,
            double trustImpact,
            Map<String, Object> details,
            IPlayerData playerData
    ) {}

    protected boolean canFlag(IPlayerData data) {
        return net.craftersdev.anticheat.core.CraftersAntiCheatCore.getInstance()
                .getLagCompensation().isServerHealthy();
    }

    protected double computeTrustImpact(Severity severity, double bufferAmount) {
        double base = switch (severity) {
            case LOW -> 0.5;
            case MEDIUM -> 1.5;
            case HIGH -> 3.0;
            case CRITICAL -> 5.0;
        };
        return MathUtils.clamp(base * (bufferAmount / threshold), 0.1, 10.0);
    }

    @Override
    public double getBuffer() {
        decay();
        return buffer;
    }

    @Override
    public void resetBuffer() {
        this.buffer = 0.0;
        this.lastDecay = System.currentTimeMillis();
    }

    public void onTick(IPlayerData data) {
    }
}
