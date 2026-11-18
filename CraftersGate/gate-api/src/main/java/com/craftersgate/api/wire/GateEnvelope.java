package com.craftersgate.api.wire;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Neutral description of something that happened on the server, as the core sees it.
 *
 * <p>This type is the whole point of the translation layer: it knows nothing about Bukkit.
 * No {@code Player}, no {@code Event}, no {@code World}. A satellite maps whatever it observed
 * into an envelope, the core answers with a {@link GateDecision}, and the satellite applies the
 * resulting effects using its own server objects.</p>
 *
 * <p>{@link #flags()} carries conditions the satellite already resolved (permissions, bypasses,
 * exemptions). That is deliberate: the core never queries the server, so an evaluation is pure
 * arithmetic and cannot block or cross threads.</p>
 *
 * @param seq     caller-owned sequence number, echoed back in the decision
 * @param subject player the event is about
 * @param kind    what happened, see {@link GateWire.EventKind}
 * @param flags   bit set of {@link GateWire.Flags}
 * @param args    payload, shape defined by {@link #kind()}
 */
public record GateEnvelope(long seq, UUID subject, int kind, int flags, List<GateArg> args) {

    public GateEnvelope {
        Objects.requireNonNull(subject, "subject");
        if (kind < 0 || kind > 0xFFFF) {
            throw new IllegalArgumentException("event kind out of the 16-bit range: " + kind);
        }
        Objects.requireNonNull(args, "args");
        if (args.size() > GateWire.MAX_ARGS) {
            throw new IllegalArgumentException("envelope carries " + args.size()
                    + " arguments, the limit is " + GateWire.MAX_ARGS);
        }
        args = List.copyOf(args);
    }

    /** Envelope with sequence {@code 0} and no flags, which is what most call sites want. */
    public static GateEnvelope of(int kind, UUID subject) {
        return new GateEnvelope(0L, subject, kind, 0, List.of());
    }

    public GateEnvelope at(long seq) {
        return new GateEnvelope(seq, subject, kind, flags, args);
    }

    public GateEnvelope withFlags(int flags) {
        return new GateEnvelope(seq, subject, kind, flags, args);
    }

    public GateEnvelope with(GateArg arg) {
        List<GateArg> merged = new ArrayList<>(args);
        merged.add(arg);
        return new GateEnvelope(seq, subject, kind, flags, merged);
    }

    public boolean hasFlag(int flag) {
        return (flags & flag) != 0;
    }

    public byte[] encode() {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(48);
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.write(GateWire.MAGIC_ENVELOPE);
            out.writeShort(GateWire.VERSION);
            out.writeShort(kind);
            out.writeLong(seq);
            out.writeLong(subject.getMostSignificantBits());
            out.writeLong(subject.getLeastSignificantBits());
            out.writeInt(flags);

            out.writeShort(args.size());
            for (GateArg arg : args) {
                GateArg.write(out, arg);
            }
        } catch (IOException failure) {
            throw new GateCodecException("could not encode envelope", failure);
        }
        return buffer.toByteArray();
    }

    /**
     * Strict decoder.
     *
     * <p>Used by the bridge test and by any satellite that wants to replay a recorded message.
     * Throws {@link GateCodecException} on anything malformed rather than guessing.</p>
     */
    public static GateEnvelope decode(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        if (bytes.length > GateWire.MAX_MESSAGE_BYTES) {
            throw new GateCodecException("envelope of " + bytes.length + " bytes exceeds the limit");
        }

        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            byte[] magic = in.readNBytes(GateWire.MAGIC_ENVELOPE.length);
            if (!Arrays.equals(magic, GateWire.MAGIC_ENVELOPE)) {
                throw new GateCodecException("not an envelope: bad magic bytes");
            }
            int version = in.readUnsignedShort();
            if (version != GateWire.VERSION) {
                throw new GateCodecException("unsupported layout version " + version
                        + ", this build speaks " + GateWire.VERSION);
            }

            int kind = in.readUnsignedShort();
            long seq = in.readLong();
            long mostSignificant = in.readLong();
            long leastSignificant = in.readLong();
            int flags = in.readInt();

            int argCount = in.readUnsignedShort();
            if (argCount > GateWire.MAX_ARGS) {
                throw new GateCodecException("envelope carries " + argCount + " arguments, the limit is "
                        + GateWire.MAX_ARGS);
            }
            List<GateArg> args = new ArrayList<>(argCount);
            for (int index = 0; index < argCount; index++) {
                args.add(GateArg.read(in));
            }

            if (in.available() != 0) {
                throw new GateCodecException(in.available() + " trailing bytes after the envelope body");
            }
            return new GateEnvelope(seq, new UUID(mostSignificant, leastSignificant), kind, flags, args);
        } catch (IOException failure) {
            throw new GateCodecException("could not decode envelope", failure);
        }
    }
}
