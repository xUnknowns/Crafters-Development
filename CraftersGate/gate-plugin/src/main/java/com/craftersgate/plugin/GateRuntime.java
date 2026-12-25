package com.craftersgate.plugin;

import com.craftersgate.api.CraftersGateApi;
import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.GateTransport;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateCodecException;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.plugin.actuator.GateActuator;
import com.craftersgate.plugin.natives.NativeGate;

import java.util.Objects;

/**
 * {@link CraftersGateApi} backed by the JNI bridge and the actuator.
 *
 * <p>Thin on purpose: it exists so satellites never touch {@code NativeGate} or the actuator
 * directly, and the "library not loaded" contract is expressed in exactly one place.</p>
 */
public final class GateRuntime implements CraftersGateApi, GateTransport {

    private final GatePlatform platform;
    private final GateActuator actuator;

    public GateRuntime(GatePlatform platform, GateActuator actuator) {
        this.platform = Objects.requireNonNull(platform, "platform");
        this.actuator = Objects.requireNonNull(actuator, "actuator");
    }

    @Override
    public String ping() {
        return NativeGate.ping();
    }

    @Override
    public int protocolVersion() {
        return NativeGate.protocolVersion();
    }

    @Override
    public GatePlatform platform() {
        return platform;
    }

    @Override
    public boolean isNativeLoaded() {
        return NativeGate.isLoaded();
    }

    @Override
    public GateDecision process(GateEnvelope envelope) {
        if (!isNativeLoaded()) {
            throw new IllegalStateException("CraftersGate native core is not loaded");
        }
        // decodeOrCancel turns a null or unreadable answer into a cancel, so no caller has to
        // remember to handle a broken bridge.
        return GateDecision.decodeOrCancel(NativeGate.process(envelope.encode()));
    }

    @Override
    public GateDecision dispatch(GateEnvelope envelope) {
        GateDecision decision = process(envelope);
        actuator.apply(envelope, decision);
        return decision;
    }

    @Override
    public void registerEffect(GateEffectHandler handler) {
        actuator.registerEffect(handler);
    }

    /**
     * Class-loader neutral bridge used by satellites that embed their own copy of {@code gate-api}.
     *
     * <p>Deliberately does <em>not</em> apply the effects. The caller owns the handlers, so it owns
     * the application; this entry point only decides. Never throws and never returns null.</p>
     */
    @Override
    public byte[] exchange(byte[] request) {
        if (!isNativeLoaded()) {
            return GateDecision.cancel(0L, "gate.error.native_not_loaded").encode();
        }
        if (request == null || request.length == 0) {
            return GateDecision.cancel(0L, "gate.error.empty_request").encode();
        }
        if (request.length > com.craftersgate.api.wire.GateWire.MAX_MESSAGE_BYTES) {
            return GateDecision.cancel(0L,
                    "gate.error.payload_too_large: " + request.length + " bytes (max "
                            + com.craftersgate.api.wire.GateWire.MAX_MESSAGE_BYTES + ")").encode();
        }

        GateEnvelope envelope;
        try {
            envelope = GateEnvelope.decode(request);
        } catch (GateCodecException failure) {
            // The core would answer with the same failure decision, but reaching it is pointless
            // when the bytes cannot be framed in the first place.
            return GateDecision.cancel(0L, "gate.error.malformed_envelope: " + failure.getMessage())
                    .encode();
        }

        try {
            return process(envelope).encode();
        } catch (RuntimeException failure) {
            return GateDecision.cancel(envelope.seq(), "gate.error.core_failure: " + failure.getMessage())
                    .encode();
        }
    }

    /**
     * Class-loader neutral dispatch entry point that evaluates the envelope and applies any
     * returned CraftersGate-owned effects (such as {@code AuthSessionGuard} state updates).
     */
    public byte[] dispatchBytes(byte[] request) {
        if (!isNativeLoaded()) {
            return GateDecision.cancel(0L, "gate.error.native_not_loaded").encode();
        }
        if (request == null || request.length == 0
                || request.length > com.craftersgate.api.wire.GateWire.MAX_MESSAGE_BYTES) {
            return GateDecision.cancel(0L, "gate.error.invalid_request").encode();
        }
        GateEnvelope envelope;
        try {
            envelope = GateEnvelope.decode(request);
        } catch (GateCodecException failure) {
            return GateDecision.cancel(0L, "gate.error.malformed_envelope: " + failure.getMessage())
                    .encode();
        }
        try {
            return dispatch(envelope).encode();
        } catch (RuntimeException failure) {
            return GateDecision.cancel(envelope.seq(), "gate.error.core_failure: " + failure.getMessage())
                    .encode();
        }
    }
}
