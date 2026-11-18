package com.craftersstaff.plugin.gate;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Applies the effects the core returned, on the main thread.
 *
 * <p>Same three guarantees as CraftersGate's own actuator, because they are the contract of the
 * domain and not of one plugin:</p>
 * <ul>
 *   <li>One scheduler hop per decision, never one per effect.</li>
 *   <li>One player lookup per decision, so a handler cannot observe two different objects.</li>
 *   <li>One {@code try/catch} per effect, so a broken handler cannot swallow the rest.</li>
 * </ul>
 *
 * <p>The handlers live here, not in CraftersGate: they touch CraftersStaff's configuration and
 * message files, which the core must never know about.</p>
 */
public final class StaffActuator {

    private static final String PREFIX = "[CraftersStaff] ";

    private final Plugin plugin;
    private final Logger logger;
    private final Map<Integer, GateEffectHandler> handlers = new ConcurrentHashMap<>();
    private final Set<Integer> reportedUnknown = ConcurrentHashMap.newKeySet();

    private final AtomicLong applied = new AtomicLong();
    private final AtomicLong skipped = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();

    public StaffActuator(Plugin plugin, Logger logger) {
        this.plugin = plugin;
        this.logger = logger;
    }

    /** Registers a handler, replacing one for the same kind. Safe to call from {@code onEnable}. */
    public void register(GateEffectHandler handler) {
        GateEffectHandler previous = handlers.put(handler.kind(), handler);
        if (previous != null && previous.getClass() != handler.getClass()) {
            logger.warning(PREFIX + "Effect " + handler.kind() + " now handled by "
                    + handler.getClass().getSimpleName() + " instead of "
                    + previous.getClass().getSimpleName() + ".");
        }
    }

    public boolean handles(int kind) {
        return handlers.containsKey(kind);
    }

    public int handlerCount() {
        return handlers.size();
    }

    public long appliedCount() {
        return applied.get();
    }

    public long skippedCount() {
        return skipped.get();
    }

    public long failedCount() {
        return failed.get();
    }

    /** Applies every effect of a decision, hopping to the main thread only when needed. */
    public void apply(GateEnvelope envelope, GateDecision decision) {
        if (decision.effects().isEmpty()) {
            return;
        }
        if (Bukkit.isPrimaryThread()) {
            applyOnMain(envelope, decision);
        } else {
            Bukkit.getScheduler().runTask(plugin, () -> applyOnMain(envelope, decision));
        }
    }

    private void applyOnMain(GateEnvelope envelope, GateDecision decision) {
        Player player = lookup(envelope);
        for (GateEffect effect : decision.effects()) {
            GateEffectHandler handler = handlers.get(effect.kind());
            if (handler == null) {
                skipped.incrementAndGet();
                if (reportedUnknown.add(effect.kind())) {
                    logger.warning(PREFIX + "No handler for effect " + effect.kind()
                            + "; it will be skipped from now on.");
                }
                continue;
            }
            try {
                handler.apply(new GateEffectContext(envelope, decision, effect, player, logger));
                applied.incrementAndGet();
            } catch (RuntimeException failure) {
                failed.incrementAndGet();
                logger.log(Level.WARNING, PREFIX + "Effect " + effect.kind() + " failed for "
                        + envelope.subject() + ": " + failure.getMessage(), failure);
            }
        }
    }

    private Player lookup(GateEnvelope envelope) {
        try {
            return Bukkit.getPlayer(envelope.subject());
        } catch (RuntimeException failure) {
            logger.log(Level.FINE, PREFIX + "Could not resolve " + envelope.subject(), failure);
            return null;
        }
    }
}
