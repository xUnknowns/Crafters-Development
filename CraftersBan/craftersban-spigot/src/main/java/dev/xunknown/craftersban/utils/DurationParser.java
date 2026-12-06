package dev.xunknown.craftersban.utils;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateWire;
import dev.xunknown.craftersban.gate.BanEnvelopes;
import dev.xunknown.craftersban.gate.BanGate;

/** Thin duration bridge delegating parsing and formatting to Rust ({@code gate-protocol::ban}). */
public class DurationParser {

    public static long parseDuration(String duration) {
        if (duration == null) {
            return -1L;
        }
        BanGate gate = BanGate.active();
        if (gate == null) {
            return -2L;
        }
        GateDecision decision = gate.send(BanEnvelopes.parseDuration(duration));
        if (!decision.allowed()) {
            return -2L;
        }
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.DURATION_PARSED && !effect.args().isEmpty()) {
                return BanEnvelopes.asLong(effect.args().get(0));
            }
        }
        return -2L;
    }

    public static long parse(String duration) {
        return parseDuration(duration);
    }

    public static String formatDuration(long millis) {
        BanGate gate = BanGate.active();
        if (gate == null) {
            return millis == -1L ? "Permanent" : (millis + "ms");
        }
        GateDecision decision = gate.send(BanEnvelopes.formatDuration(millis));
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.DURATION_PARSED && effect.args().size() >= 2) {
                return BanEnvelopes.asText(effect.args().get(1));
            }
        }
        return millis == -1L ? "Permanent" : "0s";
    }
}
