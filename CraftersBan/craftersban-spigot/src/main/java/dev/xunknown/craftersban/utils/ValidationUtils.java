package dev.xunknown.craftersban.utils;

import com.craftersgate.api.wire.GateWire;
import dev.xunknown.craftersban.gate.BanEnvelopes;
import dev.xunknown.craftersban.gate.BanGate;

/** Thin validation bridge delegating checks to Rust ({@code BanEvent.VALIDATE_INPUT}). */
public class ValidationUtils {

    public static boolean isValidUUID(String uuid) {
        return check(GateWire.BanValidationKind.UUID, uuid);
    }

    public static boolean isValidIP(String ip) {
        return check(GateWire.BanValidationKind.IP, ip);
    }

    public static boolean isValidUsername(String username) {
        return check(GateWire.BanValidationKind.USERNAME, username);
    }

    public static boolean isValidDuration(String duration) {
        return check(GateWire.BanValidationKind.DURATION, duration);
    }

    private static boolean check(int kind, String value) {
        if (value == null) {
            return false;
        }
        BanGate gate = BanGate.active();
        return gate != null && gate.send(BanEnvelopes.validateInput(kind, value)).allowed();
    }
}
