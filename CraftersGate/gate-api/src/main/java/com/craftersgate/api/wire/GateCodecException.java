package com.craftersgate.api.wire;

/**
 * Thrown when a message cannot be encoded or decoded.
 *
 * <p>Always a programming error or a Java/core version mismatch, never a server condition: a
 * malformed payload coming back from the core is handled by
 * {@link GateDecision#decodeOrCancel(byte[])} instead of surfacing here.</p>
 */
public class GateCodecException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    public GateCodecException(String message) {
        super(message);
    }

    public GateCodecException(String message, Throwable cause) {
        super(message, cause);
    }
}
