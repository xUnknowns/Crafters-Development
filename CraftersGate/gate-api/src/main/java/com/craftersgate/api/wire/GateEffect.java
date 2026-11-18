package com.craftersgate.api.wire;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * A side action the caller must perform after applying the verdict.
 *
 * <p>The core returns effects, it never executes them. That is what keeps every server mutation
 * on the main thread and inside the plugin that owns the world: the core cannot touch Bukkit,
 * so it cannot break thread safety by accident.</p>
 *
 * <p>{@link #args()} carries the payload; its shape is defined by the effect kind. For
 * {@link GateWire.EffectKind#NOTICE} the single argument is a {@link GateArg.Text} message key
 * that the satellite resolves against its own locale files, so the core never owns user-facing
 * strings.</p>
 */
public record GateEffect(int kind, List<GateArg> args) {

    public GateEffect {
        if (kind < 0 || kind > 0xFFFF) {
            throw new IllegalArgumentException("effect kind out of the 16-bit range: " + kind);
        }
        Objects.requireNonNull(args, "args");
        if (args.size() > GateWire.MAX_ARGS) {
            throw new IllegalArgumentException("effect carries " + args.size()
                    + " arguments, the limit is " + GateWire.MAX_ARGS);
        }
        args = List.copyOf(args);
    }

    public static GateEffect of(int kind) {
        return new GateEffect(kind, List.of());
    }

    /** Convenience factory for the notice effect every satellite is expected to support. */
    public static GateEffect notice(String messageKey) {
        return new GateEffect(GateWire.EffectKind.NOTICE, List.of(GateArg.text(messageKey)));
    }

    /** The message key of a {@link GateWire.EffectKind#NOTICE} effect, if this is one. */
    public Optional<String> noticeKey() {
        if (kind != GateWire.EffectKind.NOTICE || args.size() != 1) {
            return Optional.empty();
        }
        return args.get(0) instanceof GateArg.Text text ? Optional.of(text.value()) : Optional.empty();
    }

    void writeTo(DataOutputStream out) throws IOException {
        out.writeShort(kind);
        out.writeShort(args.size());
        for (GateArg arg : args) {
            GateArg.write(out, arg);
        }
    }

    static GateEffect readFrom(DataInputStream in) throws IOException {
        int kind = in.readUnsignedShort();
        int count = in.readUnsignedShort();
        if (count > GateWire.MAX_ARGS) {
            throw new GateCodecException("effect carries " + count + " arguments, the limit is "
                    + GateWire.MAX_ARGS);
        }
        List<GateArg> args = new java.util.ArrayList<>(count);
        for (int index = 0; index < count; index++) {
            args.add(GateArg.read(in));
        }
        return new GateEffect(kind, args);
    }
}
