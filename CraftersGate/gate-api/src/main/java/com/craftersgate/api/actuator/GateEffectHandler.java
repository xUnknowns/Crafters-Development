package com.craftersgate.api.actuator;

/**
 * Applies one kind of {@link com.craftersgate.api.wire.GateEffect} to the server.
 *
 * <p>The core never performs an action: it returns effects, and something has to turn them into
 * world state. That "something" is a handler. CraftersGate ships handlers for the effects it
 * defines itself, and a satellite registers its own through
 * {@link com.craftersgate.api.CraftersGateApi#registerEffect(GateEffectHandler)}.</p>
 *
 * <p>Contract for implementations:</p>
 * <ul>
 *   <li>Always called on the server main thread, so touching the world is safe.</li>
 *   <li>Must be idempotent enough to be replayed: the same decision may be applied twice after a
 *       scheduler hiccup.</li>
 *   <li>Must not throw. A handler that throws is contained and counted, but it also means the
 *       effect silently does not happen, so log instead of failing.</li>
 *   <li>The subject may be offline. Check {@link GateEffectContext#onlinePlayer()} before acting
 *       on it; a handler for an offline-safe effect can simply ignore the player.</li>
 * </ul>
 */
public interface GateEffectHandler {

    /** Effect kind this handler claims, see {@link com.craftersgate.api.wire.GateWire.EffectKind}. */
    int kind();

    void apply(GateEffectContext context);
}
