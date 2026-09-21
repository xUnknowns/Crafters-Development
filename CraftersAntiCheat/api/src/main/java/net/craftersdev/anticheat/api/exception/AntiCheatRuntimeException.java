package net.craftersdev.anticheat.api.exception;

/**
 * Generic unchecked runtime exception thrown by the anti-cheat API
 * when an internal error or misconfiguration prevents normal operation.
 * <p>
 * External plugins may catch this exception to gracefully degrade behaviour
 * when the anti-cheat is in an inconsistent state.
 */
public class AntiCheatRuntimeException extends RuntimeException {

    public AntiCheatRuntimeException() {
        super();
    }

    public AntiCheatRuntimeException(String message) {
        super(message);
    }

    public AntiCheatRuntimeException(String message, Throwable cause) {
        super(message, cause);
    }

    public AntiCheatRuntimeException(Throwable cause) {
        super(cause);
    }
}
