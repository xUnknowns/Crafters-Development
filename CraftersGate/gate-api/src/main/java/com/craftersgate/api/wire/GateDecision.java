package com.craftersgate.api.wire;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * What the core decided about one envelope.
 *
 * <p>Decode this with {@link #decodeOrCancel(byte[])} when the bytes come from the native
 * library: it never throws, and anything unreadable becomes a {@link Verdict#CANCEL}. A bridge
 * that cannot be understood must never let an action through.</p>
 *
 * @param seq     echo of {@link GateEnvelope#seq()}, so a caller can match request to answer
 * @param verdict what to do with the originating event
 * @param reason  diagnostic code ({@code gate.rule.*} / {@code gate.error.*}), or {@code null}
 * @param effects side actions to apply after the verdict, in order
 */
public record GateDecision(long seq, Verdict verdict, String reason, List<GateEffect> effects) {

    /** Values of {@link #verdict()} on the wire. Mirrors {@code gate_protocol::wire::verdict}. */
    public enum Verdict {
        ALLOW,
        CANCEL,
        DENY,

        /** A verdict this build does not know. Treated as {@link #CANCEL} everywhere. */
        UNKNOWN;

        static Verdict fromWire(int raw) {
            return switch (raw) {
                case 0 -> ALLOW;
                case 1 -> CANCEL;
                case 2 -> DENY;
                default -> UNKNOWN;
            };
        }

        /** Encoding an unknown verdict collapses it to {@link #CANCEL}: fail closed. */
        int toWire() {
            return switch (this) {
                case ALLOW -> 0;
                case CANCEL, UNKNOWN -> 1;
                case DENY -> 2;
            };
        }
    }

    public GateDecision {
        Objects.requireNonNull(verdict, "verdict");
        Objects.requireNonNull(effects, "effects");
        if (effects.size() > GateWire.MAX_EFFECTS) {
            throw new IllegalArgumentException("decision carries " + effects.size()
                    + " effects, the limit is " + GateWire.MAX_EFFECTS);
        }
        effects = List.copyOf(effects);
    }

    public static GateDecision allow(long seq) {
        return new GateDecision(seq, Verdict.ALLOW, null, List.of());
    }

    public static GateDecision cancel(long seq, String reason) {
        return new GateDecision(seq, Verdict.CANCEL, reason, List.of());
    }

    public static GateDecision deny(long seq, String reason) {
        return new GateDecision(seq, Verdict.DENY, reason, List.of());
    }

    public boolean allowed() {
        return verdict == Verdict.ALLOW;
    }

    public GateDecision with(GateEffect effect) {
        List<GateEffect> merged = new ArrayList<>(effects);
        merged.add(effect);
        return new GateDecision(seq, verdict, reason, merged);
    }

    public byte[] encode() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(48);
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.write(GateWire.MAGIC_DECISION);
            out.writeShort(GateWire.VERSION);
            out.writeByte(verdict.toWire());
            out.writeLong(seq);

            byte[] reasonBytes = reason == null ? new byte[0] : reason.getBytes(StandardCharsets.UTF_8);
            if (reasonBytes.length > GateWire.MAX_TEXT_BYTES) {
                throw new GateCodecException("decision reason of " + reasonBytes.length
                        + " bytes exceeds the " + GateWire.MAX_TEXT_BYTES + " byte limit");
            }
            out.writeShort(reasonBytes.length);
            out.write(reasonBytes);

            out.writeShort(effects.size());
            for (GateEffect effect : effects) {
                effect.writeTo(out);
            }
        } catch (IOException failure) {
            throw new GateCodecException("could not encode decision", failure);
        }
        return buffer.toByteArray();
    }

    /** Strict decoder. Throws {@link GateCodecException} on anything malformed. */
    public static GateDecision decode(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length > GateWire.MAX_MESSAGE_BYTES) {
            throw new GateCodecException("decision of " + bytes.length + " bytes exceeds the limit");
        }

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            byte[] magic = in.readNBytes(GateWire.MAGIC_DECISION.length);
            if (!Arrays.equals(magic, GateWire.MAGIC_DECISION)) {
                throw new GateCodecException("not a decision: bad magic bytes");
            }
            int version = in.readUnsignedShort();
            if (version != GateWire.VERSION) {
                throw new GateCodecException("unsupported layout version " + version
                        + ", this build speaks " + GateWire.VERSION);
            }

            Verdict verdict = Verdict.fromWire(in.readUnsignedByte());
            long seq = in.readLong();

            int reasonLength = in.readUnsignedShort();
            if (reasonLength > GateWire.MAX_TEXT_BYTES) {
                throw new GateCodecException("decision reason of " + reasonLength + " bytes exceeds the limit");
            }
            byte[] reasonBytes = in.readNBytes(reasonLength);
            if (reasonBytes.length != reasonLength) {
                throw new GateCodecException("truncated decision reason");
            }
            String reason = reasonLength == 0 ? null : new String(reasonBytes, StandardCharsets.UTF_8);

            int effectCount = in.readUnsignedShort();
            if (effectCount > GateWire.MAX_EFFECTS) {
                throw new GateCodecException("decision carries " + effectCount + " effects, the limit is "
                        + GateWire.MAX_EFFECTS);
            }
            List<GateEffect> effects = new ArrayList<>(effectCount);
            for (int index = 0; index < effectCount; index++) {
                effects.add(GateEffect.readFrom(in));
            }

            if (in.available() != 0) {
                throw new GateCodecException(in.available() + " trailing bytes after the decision body");
            }
            return new GateDecision(seq, verdict, reason, effects);
        } catch (IOException failure) {
            throw new GateCodecException("could not decode decision", failure);
        }
    }

    /**
     * Non-throwing decoder for bytes produced by the native library.
     *
     * <p>A {@code null}, empty or unreadable response becomes a {@link Verdict#CANCEL} carrying
     * the cause, so a broken bridge degrades into "nothing happens" instead of "anything goes".</p>
     */
    public static GateDecision decodeOrCancel(byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            return cancel(0L, "gate.error.empty_response");
        }
        try {
            return decode(bytes);
        } catch (GateCodecException failure) {
            return cancel(0L, "gate.error.malformed_decision: " + failure.getMessage());
        }
    }
}
