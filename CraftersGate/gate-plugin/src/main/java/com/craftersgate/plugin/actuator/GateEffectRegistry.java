package com.craftersgate.plugin.actuator;

import com.craftersgate.api.actuator.GateEffectHandler;

import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Effect kind to handler lookup.
 *
 * <p>Concurrent on purpose. Registration happens during {@code onEnable}, which is single
 * threaded, but lookups happen while events are being dispatched, and a satellite may register a
 * handler lazily from an asynchronous task. A plain {@code HashMap} would be a data race for no
 * measurable gain: this is one tiny lookup per applied effect.</p>
 *
 * <p>One handler per kind. Registering a second one replaces the first instead of stacking, so
 * a reload cannot silently double the effects a kind produces.</p>
 */
public final class GateEffectRegistry {

    private final Map<Integer, GateEffectHandler> handlers = new ConcurrentHashMap<>();

    /**
     * Binds a handler to its kind.
     *
     * @return the handler previously registered for that kind, or {@code null}
     */
    public GateEffectHandler register(GateEffectHandler handler) {
        Objects.requireNonNull(handler, "handler");
        return handlers.put(handler.kind(), handler);
    }

    public Optional<GateEffectHandler> find(int kind) {
        return Optional.ofNullable(handlers.get(kind));
    }

    public boolean handles(int kind) {
        return handlers.containsKey(kind);
    }

    /** Snapshot of the claimed kinds, useful for diagnostics. */
    public Set<Integer> kinds() {
        return Set.copyOf(handlers.keySet());
    }

    public int size() {
        return handlers.size();
    }
}
