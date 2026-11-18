package com.craftersgate.api;

import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;

/**
 * Public surface of CraftersGate, obtained by satellites through Bukkit's services manager:
 *
 * <pre>{@code
 * CraftersGateApi gate = getServer().getServicesManager().load(CraftersGateApi.class);
 * }</pre>
 *
 * <p>Satellites declare {@code depend: [CraftersGate]} in their own {@code plugin.yml} so the
 * services manager is populated before their {@code onEnable} runs.</p>
 *
 * <p>Phase 1 exposed the handshake; the dispatch entry point is {@link #process(GateEnvelope)}.
 * Anything added later is appended to this interface, never a replacement of what is here, so a
 * satellite compiled against one release keeps working against the next.</p>
 */
public interface CraftersGateApi {

    /**
     * Round-trips a greeting through the native core.
     *
     * @return the core greeting, or a diagnostic string if the core recovered from a panic
     */
    String ping();

    /** Protocol version reported by the loaded binary. Must equal {@link GateVersions#PROTOCOL_VERSION}. */
    int protocolVersion();

    /** Platform whose binary was extracted and loaded. */
    GatePlatform platform();

    /** {@code true} once the shared library is mapped into this JVM. */
    boolean isNativeLoaded();

    /**
     * Evaluates one neutral envelope in the core and returns its decision.
     *
     * <p>Call it from the thread that owns the event: the call is synchronous and cheap, and the
     * caller stays responsible for applying {@link GateDecision#effects()} on the main thread.</p>
     *
     * <p>This never throws on a bad payload. An unreadable request, an empty response or a core
     * that recovered from a panic all resolve to {@link GateDecision.Verdict#CANCEL} with a
     * {@code gate.error.*} reason: a bridge that cannot be understood must never let an action
     * through.</p>
     *
     * @throws IllegalStateException if the native core is not loaded, which the caller is
     *                               expected to have checked through {@link #isNativeLoaded()}
     */
    GateDecision process(GateEnvelope envelope);

    /**
     * The one call a satellite normally needs: evaluate the envelope, then apply what came back.
     *
     * <p>Equivalent to {@link #process(GateEnvelope)} followed by handing the decision to the
     * actuator, with two guarantees the two-step version cannot give you:</p>
     * <ul>
     *   <li>Effects are always applied on the main thread, hopping there if the caller is not on
     *       it. A handler therefore never has to think about threading.</li>
     *   <li>A handler that throws, or an effect with no handler, cannot abort the rest of the
     *       effects or the calling event.</li>
     * </ul>
     *
     * <p>The returned decision is the same one that was applied, so the caller can still cancel
     * its own event, log the reason or react to the verdict.</p>
     */
    GateDecision dispatch(GateEnvelope envelope);

    /**
     * Adds a handler for an effect kind this Gate build does not know.
     *
     * <p>Registering a handler replaces any previous one for the same kind and is safe to call
     * from {@code onEnable}. Register handlers before sending the envelopes that produce their
     * effects: an unhandled effect is skipped and logged once, never retried.</p>
     */
    void registerEffect(GateEffectHandler handler);
}
