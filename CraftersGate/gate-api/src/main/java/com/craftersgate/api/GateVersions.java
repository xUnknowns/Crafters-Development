package com.craftersgate.api;

/**
 * Contract constants shared between the Java bridge and the native core.
 *
 * <p>{@link #PROTOCOL_VERSION} is the handshake value. It MUST be bumped in the same commit
 * that changes the binary layout of anything crossing the JNI boundary, in both
 * {@code gate-api} and {@code gate-core-rust/crates/gate-protocol}. A mismatch makes
 * CraftersGate refuse to load the native library instead of crashing later.</p>
 */
public final class GateVersions {

    /** Human readable core name, used in logs and handshake output. */
    public static final String CORE_NAME = "CraftersGate";

    /** Current wire/handshake version. Mirrors {@code gate_protocol::PROTOCOL_VERSION}. */
    public static final int PROTOCOL_VERSION = 1;

    private GateVersions() {
        throw new AssertionError("No instances.");
    }
}
