package com.craftersgate.api.wire;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * One typed value carried by an envelope or by an effect.
 *
 * <p>A closed set on purpose: the core has to be able to decode every value that can reach it,
 * so the alternatives are enumerated here and mirrored by
 * {@code gate_protocol::wire::Arg}. Adding a variant is a layout change.</p>
 */
public sealed interface GateArg {

    /** {@code i64} on the wire. */
    record LongValue(long value) implements GateArg {
    }

    /** {@code f64} on the wire, travelling as raw bits so NaN and -0.0 survive the trip. */
    record DoubleValue(double value) implements GateArg {
    }

    /** Three {@code i32} on the wire, used for block positions and offsets. */
    record Position(int x, int y, int z) implements GateArg {
    }

    /** Length-prefixed UTF-8. Capped by {@link GateWire#MAX_TEXT_BYTES}. */
    record Text(String value) implements GateArg {
        public Text {
            Objects.requireNonNull(value, "value");
        }
    }

    static GateArg of(long value) {
        return new LongValue(value);
    }

    static GateArg of(double value) {
        return new DoubleValue(value);
    }

    static GateArg position(int x, int y, int z) {
        return new Position(x, y, z);
    }

    static GateArg text(String value) {
        return new Text(value);
    }

    /**
     * Writes the tag and the payload.
     *
     * <p>Implemented with {@code instanceof} patterns rather than a pattern switch so the module
     * still compiles at the project's Java 17 baseline.</p>
     */
    static void write(DataOutputStream out, GateArg arg) throws IOException {
        if (arg instanceof LongValue value) {
            out.writeByte(GateWire.ArgTag.LONG);
            out.writeLong(value.value());
        } else if (arg instanceof DoubleValue value) {
            out.writeByte(GateWire.ArgTag.DECIMAL);
            out.writeLong(Double.doubleToRawLongBits(value.value()));
        } else if (arg instanceof Position value) {
            out.writeByte(GateWire.ArgTag.POSITION);
            out.writeInt(value.x());
            out.writeInt(value.y());
            out.writeInt(value.z());
        } else if (arg instanceof Text value) {
            byte[] bytes = value.value().getBytes(StandardCharsets.UTF_8);
            if (bytes.length > GateWire.MAX_TEXT_BYTES) {
                throw new GateCodecException("text argument of " + bytes.length
                        + " bytes exceeds the " + GateWire.MAX_TEXT_BYTES + " byte limit");
            }
            out.writeByte(GateWire.ArgTag.TEXT);
            out.writeShort(bytes.length);
            out.write(bytes);
        } else {
            throw new GateCodecException("unencodable argument: " + arg.getClass().getName());
        }
    }

    static GateArg read(DataInputStream in) throws IOException {
        int tag = in.readUnsignedByte();
        switch (tag) {
            case GateWire.ArgTag.LONG:
                return new LongValue(in.readLong());
            case GateWire.ArgTag.DECIMAL:
                return new DoubleValue(Double.longBitsToDouble(in.readLong()));
            case GateWire.ArgTag.POSITION:
                return new Position(in.readInt(), in.readInt(), in.readInt());
            case GateWire.ArgTag.TEXT:
                int length = in.readUnsignedShort();
                if (length > GateWire.MAX_TEXT_BYTES) {
                    throw new GateCodecException("text argument of " + length + " bytes exceeds the limit");
                }
                byte[] bytes = in.readNBytes(length);
                if (bytes.length != length) {
                    throw new GateCodecException("truncated text argument: expected " + length
                            + " bytes, read " + bytes.length);
                }
                return new Text(new String(bytes, StandardCharsets.UTF_8));
            default:
                throw new GateCodecException("unknown argument tag " + tag);
        }
    }
}
