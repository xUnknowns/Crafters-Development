package com.craftersgate.plugin;

import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateCodecException;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.actuator.GateActuator;
import com.craftersgate.plugin.actuator.GateEffectRegistry;
import com.craftersgate.plugin.actuator.GateThreads;
import com.craftersgate.plugin.natives.NativeGate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cross-language verification of the message bus.
 *
 * <p>The value of this test is that the two codecs never see each other: the envelope is written
 * by Java, decoded by Rust, answered by Rust and decoded by Java again. A divergence in endianness,
 * field order, a missing length prefix or a wrong record layout fails here, not on a server.</p>
 */
@DisplayName("CraftersGate message bus")
class GateEngineTest {

    private static final UUID PLAYER = UUID.fromString("8f2a1d34-5c6b-4e7f-9a01-b2c3d4e5f607");

    private static GateRuntime runtime;

    @BeforeAll
    static void loadNativeCore() {
        String configured = System.getProperty("gate.native.lib", "").trim();
        assertFalse(configured.isEmpty(), "gate.native.lib is not set; run the build through Maven");

        Path library = Paths.get(configured).toAbsolutePath();
        assertTrue(Files.isRegularFile(library),
                "Native library was not built at " + library + " (run `cargo build --release`)");

        NativeGate.load(library);
        runtime = new GateRuntime(GatePlatform.current(), newActuator(new GateEffectRegistry()));
    }

    private static GateActuator newActuator(GateEffectRegistry registry) {
        return new GateActuator(registry, subject -> null, GateThreads.inline(),
                Logger.getLogger("CraftersGateTest"));
    }

    @Test
    @DisplayName("a locked movement is cancelled and comes with a notice")
    void lockedMovementIsCancelledWithANotice() {
        GateEnvelope envelope = GateEnvelope.of(GateWire.EventKind.PLAYER_MOVE, PLAYER)
                .at(7)
                .withFlags(GateWire.Flags.MOVEMENT_LOCKED)
                .with(GateArg.position(0, 64, 0))
                .with(GateArg.position(0, 64, 1))
                .with(GateArg.of(0.07d));

        GateDecision decision = runtime.process(envelope);

        assertEquals(7L, decision.seq(), "the decision must echo the envelope sequence");
        assertEquals(GateDecision.Verdict.CANCEL, decision.verdict());
        assertEquals("gate.rule.movement_locked", decision.reason());
        assertEquals(1, decision.effects().size());
        assertEquals("gate.notice.movement_locked", decision.effects().get(0).noticeKey().orElse(null));

        System.out.println("[CraftersGate] Rust decided -> " + decision.verdict()
                + " | reason=" + decision.reason()
                + " | notice=" + decision.effects().get(0).noticeKey().orElse("none"));
    }

    @Test
    @DisplayName("the same event without the flag is allowed and produces no effects")
    void unlockedMovementIsAllowed() {
        GateEnvelope envelope = GateEnvelope.of(GateWire.EventKind.PLAYER_MOVE, PLAYER)
                .with(GateArg.position(0, 64, 0));

        GateDecision decision = runtime.process(envelope);

        assertTrue(decision.allowed(), "an unlocked movement must not be cancelled");
        assertTrue(decision.effects().isEmpty(), "an allow decision must not carry effects");
    }

    @Test
    @DisplayName("an event kind the core does not own passes straight through")
    void unknownKindsPassThrough() {
        GateEnvelope envelope = GateEnvelope.of(9_999, PLAYER)
                .withFlags(GateWire.Flags.MOVEMENT_LOCKED);

        assertTrue(runtime.process(envelope).allowed(),
                "a satellite must be able to adopt a new event without a core release");
    }

    @Test
    @DisplayName("a corrupt request fails closed instead of crashing the JVM")
    void aCorruptRequestFailsClosed() {
        byte[] bytes = GateEnvelope.of(GateWire.EventKind.PLAYER_MOVE, PLAYER)
                .withFlags(GateWire.Flags.MOVEMENT_LOCKED)
                .encode();
        bytes[0] ^= 0xFF; // break the magic bytes

        GateDecision decision = GateDecision.decodeOrCancel(NativeGate.process(bytes));

        assertFalse(decision.allowed(), "an unreadable request must never be allowed");
        assertEquals(GateDecision.Verdict.CANCEL, decision.verdict());

        String reason = decision.reason();
        assertNotNull(reason, "a failure must explain itself");
        assertTrue(reason.startsWith("gate.error.malformed_envelope"), "unexpected reason: " + reason);
    }

    @Test
    @DisplayName("the Java codec is a faithful mirror of itself")
    void theCodecRoundTripsInJavaAlone() {
        GateEnvelope envelope = GateEnvelope.of(GateWire.EventKind.BLOCK_BREAK, PLAYER)
                .at(1_234_567_890L)
                .withFlags(GateWire.Flags.INTERACTION_LOCKED)
                .with(GateArg.of(-9_000_000_000L))
                .with(GateArg.of(0.125d))
                .with(GateArg.position(-1, 64, 2_000))
                .with(GateArg.text("hola"));

        assertEquals(envelope, GateEnvelope.decode(envelope.encode()));
        assertEquals(envelope.subject(), GateEnvelope.decode(envelope.encode()).subject());
    }

    @Test
    @DisplayName("a decision is not accepted as an envelope")
    void messageTypesCannotBeConfused() {
        byte[] decision = GateDecision.allow(1).encode();

        assertThrows(GateCodecException.class, () -> GateEnvelope.decode(decision));
    }

    @Test
    @DisplayName("dispatch evaluates in Rust and applies the effect through the actuator")
    void dispatchAppliesWhatTheCoreDecided() {
        List<String> delivered = new ArrayList<>();
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(new GateEffectHandler() {
            @Override
            public int kind() {
                return GateWire.EffectKind.NOTICE;
            }

            @Override
            public void apply(GateEffectContext context) {
                context.effect().noticeKey().ifPresent(delivered::add);
            }
        });

        GateRuntime dispatching = new GateRuntime(GatePlatform.current(), newActuator(registry));
        GateDecision decision = dispatching.dispatch(
                GateEnvelope.of(GateWire.EventKind.CHAT, PLAYER).withFlags(GateWire.Flags.CHAT_LOCKED));

        assertEquals(GateDecision.Verdict.CANCEL, decision.verdict());
        assertEquals(List.of("gate.notice.chat_locked"), delivered,
                "the effect the core returned must reach the handler exactly once");
    }

    @Test
    @DisplayName("dispatch of an allowed event applies nothing")
    void dispatchOfAnAllowedEventAppliesNothing() {
        List<String> delivered = new ArrayList<>();
        GateEffectRegistry registry = new GateEffectRegistry();
        registry.register(new GateEffectHandler() {
            @Override
            public int kind() {
                return GateWire.EffectKind.NOTICE;
            }

            @Override
            public void apply(GateEffectContext context) {
                context.effect().noticeKey().ifPresent(delivered::add);
            }
        });

        GateRuntime dispatching = new GateRuntime(GatePlatform.current(), newActuator(registry));
        GateDecision decision = dispatching.dispatch(GateEnvelope.of(GateWire.EventKind.CHAT, PLAYER));

        assertTrue(decision.allowed());
        assertTrue(delivered.isEmpty(), "an allow decision must not trigger side effects");
    }
}
