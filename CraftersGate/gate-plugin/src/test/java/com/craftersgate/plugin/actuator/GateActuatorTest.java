package com.craftersgate.plugin.actuator;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Rules the actuator must hold no matter what a handler does.
 *
 * <p>No server is started: the player lookup and the scheduler are the two seams through which
 * Bukkit enters, and both are replaced here. Everything else under test is the real code.</p>
 */
@DisplayName("Effect actuator")
class GateActuatorTest {

    private static final UUID SUBJECT = UUID.fromString("3d1f7c88-1b52-4a2e-9f6d-7a0b1c2d3e4f");
    private static final int KIND_A = 100;
    private static final int KIND_B = 101;

    private final Logger logger = Logger.getLogger("CraftersGateActuatorTest");

    private static GateEnvelope envelope() {
        return GateEnvelope.of(GateWire.EventKind.PLAYER_MOVE, SUBJECT);
    }

    private static GateDecision decisionWith(int... kinds) {
        GateDecision decision = GateDecision.cancel(1L, "gate.rule.test");
        for (int kind : kinds) {
            decision = decision.with(GateEffect.of(kind));
        }
        return decision;
    }

    private GateActuator actuator(GateEffectRegistry registry, GateThreads threads) {
        return new GateActuator(registry, subject -> null, threads, logger);
    }

    @Test
    @DisplayName("every effect reaches the handler that claims its kind")
    void everyEffectReachesItsHandler() {
        GateEffectRegistry registry = new GateEffectRegistry();
        CountingHandler first = new CountingHandler(KIND_A);
        CountingHandler second = new CountingHandler(KIND_B);
        registry.register(first);
        registry.register(second);

        GateActuator actuator = actuator(registry, GateThreads.inline());
        actuator.apply(envelope(), decisionWith(KIND_A, KIND_B));

        assertEquals(1, first.calls);
        assertEquals(1, second.calls);
        assertEquals(2, actuator.appliedCount());
        assertEquals(0, actuator.failedCount());
        assertEquals(0, actuator.skippedCount());
    }

    @Test
    @DisplayName("a handler that throws does not stop the remaining effects")
    void aFailingHandlerDoesNotStopTheRemainingEffects() {
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(new FailingHandler(KIND_A));
        CountingHandler survivor = new CountingHandler(KIND_B);
        registry.register(survivor);

        GateActuator actuator = actuator(registry, GateThreads.inline());
        actuator.apply(envelope(), decisionWith(KIND_A, KIND_B));

        assertEquals(1, survivor.calls, "the effect after the failure must still be applied");
        assertEquals(1, actuator.failedCount());
        assertEquals(1, actuator.appliedCount());
    }

    @Test
    @DisplayName("an effect nobody claims is skipped, never fatal")
    void anUnhandledEffectIsSkipped() {
        GateActuator actuator = actuator(new GateEffectRegistry(), GateThreads.inline());

        actuator.apply(envelope(), decisionWith(KIND_A));

        assertEquals(1, actuator.skippedCount());
        assertEquals(0, actuator.appliedCount());
        assertEquals(0, actuator.failedCount(), "a missing handler is not a handler failure");
    }

    @Test
    @DisplayName("a decision without effects touches neither the scheduler nor the handlers")
    void aDecisionWithoutEffectsDoesNothing() {
        RecordingThreads threads = new RecordingThreads(true);
        CountingHandler handler = new CountingHandler(KIND_A);
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(handler);

        actuator(registry, threads).apply(envelope(), GateDecision.allow(1L));

        assertEquals(0, threads.hops, "an allow decision must not be rescheduled");
        assertEquals(0, handler.calls);
    }

    @Test
    @DisplayName("application hops to the main thread when dispatched from another one")
    void applicationHopsToTheMainThread() {
        RecordingThreads threads = new RecordingThreads(false);
        CountingHandler handler = new CountingHandler(KIND_A);
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(handler);

        actuator(registry, threads).apply(envelope(), decisionWith(KIND_A));

        assertEquals(1, threads.hops, "off-thread dispatch must be rescheduled exactly once");
        assertEquals(1, handler.calls, "and it must still be applied");
    }

    @Test
    @DisplayName("the subject is resolved once per decision, not once per effect")
    void theSubjectIsResolvedOnce() {
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(new CountingHandler(KIND_A));
        registry.register(new CountingHandler(KIND_B));

        AtomicInteger lookups = new AtomicInteger();
        GateActuator actuator = new GateActuator(registry, subject -> {
            lookups.incrementAndGet();
            return null;
        }, GateThreads.inline(), logger);

        actuator.apply(envelope(), decisionWith(KIND_A, KIND_B));

        assertEquals(1, lookups.get());
    }

    @Test
    @DisplayName("a failing player lookup still applies the effects that need no player")
    void aFailingPlayerLookupDoesNotLoseEffects() {
        CountingHandler handler = new CountingHandler(KIND_A);
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(handler);

        GateActuator actuator = new GateActuator(registry, subject -> {
            throw new IllegalStateException("lookup exploded");
        }, GateThreads.inline(), logger);

        actuator.apply(envelope(), decisionWith(KIND_A));

        assertEquals(1, handler.calls);
        assertEquals(1, actuator.appliedCount());
    }

    /** Counts applications without needing a server. */
    private static final class CountingHandler implements GateEffectHandler {

        private final int kind;
        private int calls;

        private CountingHandler(int kind) {
            this.kind = kind;
        }

        @Override
        public int kind() {
            return kind;
        }

        @Override
        public void apply(GateEffectContext context) {
            calls++;
        }
    }

    private static final class FailingHandler implements GateEffectHandler {

        private final int kind;

        private FailingHandler(int kind) {
            this.kind = kind;
        }

        @Override
        public int kind() {
            return kind;
        }

        @Override
        public void apply(GateEffectContext context) {
            throw new IllegalStateException("handler exploded");
        }
    }

    /** Records how often the actuator asked to be moved to the main thread. */
    private static final class RecordingThreads implements GateThreads {

        private final boolean main;
        private int hops;

        private RecordingThreads(boolean main) {
            this.main = main;
        }

        @Override
        public boolean isMain() {
            return main;
        }

        @Override
        public void runOnMain(Runnable task) {
            assertTrue(task != null, "the actuator must schedule a task, not null");
            hops++;
            task.run();
        }
    }
}
