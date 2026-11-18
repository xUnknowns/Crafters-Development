package com.craftersgate.plugin.actuator;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Turns the effects of a decision into actual server state.
 *
 * <p>The core decided; this applies. Three properties are guaranteed here so no handler has to
 * repeat the work:</p>
 *
 * <ol>
 *   <li><b>Main thread.</b> If the caller is not on it, the whole batch is rescheduled and
 *       applied in one task, in order.</li>
 *   <li><b>Isolation.</b> A handler that throws, or an effect nobody registered, degrades to a log
 *       line and a counter. It never aborts the remaining effects and never propagates into the
 *       event that triggered the dispatch.</li>
 *   <li><b>One player lookup per decision.</b> The subject is resolved once and shared by every
 *       effect of that decision, instead of once per handler.</li>
 * </ol>
 *
 * <p>Nothing here retries. An effect that failed is gone: replaying a teleport or a message after
 * the fact would act on a world state the decision no longer describes.</p>
 */
public final class GateActuator {

    private static final String PREFIX = "[CraftersGate] ";

    private final GateEffectRegistry registry;
    private final Function<UUID, Player> players;
    private final GateThreads threads;
    private final Logger logger;

    private final AtomicLong applied = new AtomicLong();
    private final AtomicLong skipped = new AtomicLong();
    private final AtomicLong failed = new AtomicLong();

    /** Kinds already reported as unhandled, so a hot path cannot flood the console. */
    private final Set<Integer> reportedUnknown = ConcurrentHashMap.newKeySet();

    /**
     * @param registry effect kind to handler lookup
     * @param players  resolves a subject to an online player, returning {@code null} when absent
     * @param threads  main-thread hop, see {@link GateThreads}
     * @param logger   logger of the owning plugin
     */
    public GateActuator(
            GateEffectRegistry registry,
            Function<UUID, Player> players,
            GateThreads threads,
            Logger logger) {

        this.registry = Objects.requireNonNull(registry, "registry");
        this.players = Objects.requireNonNull(players, "players");
        this.threads = Objects.requireNonNull(threads, "threads");
        this.logger = Objects.requireNonNull(logger, "logger");
    }

    public GateEffectRegistry registry() {
        return registry;
    }

    /**
     * Registers a handler, reporting a replacement instead of silently honouring it.
     */
    public void registerEffect(GateEffectHandler handler) {
        GateEffectHandler previous = registry.register(handler);
        if (previous != null && previous != handler) {
            logger.info(PREFIX + "Effect kind " + handler.kind() + " now handled by "
                    + handler.getClass().getSimpleName() + " (replaced "
                    + previous.getClass().getSimpleName() + ")");
        }
    }

    /**
     * Applies every effect of {@code decision} for {@code envelope}.
     *
     * <p>Safe to call from any thread. Safe to call with an allow decision carrying effects, which
     * is how a "notify the staff" style outcome is expressed.</p>
     */
    public void apply(GateEnvelope envelope, GateDecision decision) {
        Objects.requireNonNull(envelope, "envelope");
        Objects.requireNonNull(decision, "decision");

        if (decision.effects().isEmpty()) {
            return;
        }

        // The decisions are already made; only the application needs the main thread.
        if (threads.isMain()) {
            applyOnMain(envelope, decision);
        } else {
            threads.runOnMain(() -> applyOnMain(envelope, decision));
        }
    }

    private void applyOnMain(GateEnvelope envelope, GateDecision decision) {
        Player player = resolvePlayer(envelope.subject());

        for (GateEffect effect : decision.effects()) {
            GateEffectHandler handler = registry.find(effect.kind()).orElse(null);

            if (handler == null) {
                reportUnknown(effect.kind());
                skipped.incrementAndGet();
                continue;
            }

            try {
                handler.apply(new GateEffectContext(envelope, decision, effect, player, logger));
                applied.incrementAndGet();
            } catch (RuntimeException failure) {
                failed.incrementAndGet();
                logger.log(Level.WARNING, PREFIX + "Effect " + effect.kind()
                        + " failed for " + envelope.subject() + ": " + failure.getMessage(), failure);
            }
        }
    }

    private Player resolvePlayer(UUID subject) {
        try {
            return players.apply(subject);
        } catch (RuntimeException failure) {
            // A lookup failure must not cost the effects that do not need a player.
            logger.log(Level.WARNING, PREFIX + "Could not resolve player " + subject, failure);
            return null;
        }
    }

    private void reportUnknown(int kind) {
        if (reportedUnknown.add(kind)) {
            logger.warning(PREFIX + "No handler registered for effect kind " + kind
                    + "; skipping it. Register one with CraftersGateApi#registerEffect.");
        }
    }

    /** Effects applied successfully since the plugin was enabled. */
    public long appliedCount() {
        return applied.get();
    }

    /** Effects dropped because no handler claimed their kind. */
    public long skippedCount() {
        return skipped.get();
    }

    /** Effects whose handler threw. */
    public long failedCount() {
        return failed.get();
    }
}
