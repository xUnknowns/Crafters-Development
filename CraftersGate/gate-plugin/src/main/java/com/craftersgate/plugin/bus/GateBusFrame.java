package com.craftersgate.plugin.bus;

import com.craftersgate.api.wire.GateCodecException;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.plugin.menu.GateMenu;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Framing of the proxy - backend link.
 *
 * <p>Both ends of a network install run CraftersGate. The proxy owns the core and the database;
 * the backends own the world. Everything that crosses between them is either an effect the proxy
 * already decided or an event only the backend can see (a broken block, the TPS of that server).</p>
 *
 * <p>Transport is Minecraft plugin messaging, so there is no port to open, no firewall rule and no
 * extra configuration: a channel name and the player's connection are enough. The protocol is a
 * flat binary frame, never text, because it carries the same {@code GateEnvelope} and
 * {@code GateDecision} bytes the JNI boundary uses.</p>
 *
 * <pre>
 * frame  = 'G' version type body
 * body   = depends on type, see the constants below
 * </pre>
 *
 * <p>Bukkit caps a plugin message at 32767 bytes. {@link #MAX_FRAME} stays below that so an
 * oversized menu is refused here, with a log line, instead of being silently dropped by the
 * server.</p>
 */
public final class GateBusFrame {

    /** Namespaced channel; Bukkit requires the {@code namespace:key} form since 1.13. */
    public static final String CHANNEL = "craftersgate:bus";

    /** {@code int envLength, env bytes, decision bytes} - already decided, apply on the backend. */
    public static final byte EFFECTS = 1;
    /** {@code env bytes} - something the backend observed and the core must judge. */
    public static final byte EVENT = 2;
    /** {@code Text(menuId), Int(slot), Text(click)} - a player clicked a remotely opened menu. */
    public static final byte MENU_CLICK = 3;
    /** A {@link GateMenu}: {@code Text(id), Text(title), Int(size), Int(count), items...}. */
    public static final byte MENU_OPEN = 4;
    /** {@code Int(protocol), Text(serverName)} - handshake, lets the proxy see the topology. */
    public static final byte HELLO = 5;
    /** {@code Text(uuid), Int(serverIndex)} - ask the proxy which server a player is on. */
    public static final byte WHERE_IS = 6;
    /** {@code Text(uuid), Text(serverName)} - answer to {@link #WHERE_IS}. */
    public static final byte AT_SERVER = 7;
    /** {@code Text(uuid)} - backend asks the proxy for the player's current auth lock state. */
    public static final byte AUTH_QUERY = 8;

    private static final byte MAGIC = 'G';
    private static final byte VERSION = 1;

    /** Handshake value carried by {@link #HELLO}; independent of the wire layout version. */
    public static final int PROTOCOL = VERSION;

    /** Largest frame both Bukkit and the proxies will carry. */
    public static final int MAX_FRAME = 30_000;

    private GateBusFrame() {
        throw new AssertionError("No instances.");
    }

    /** One decoded frame. {@code body} is the slice after the three header bytes. */
    public record Frame(byte type, byte[] body) {

        public DataInputStream stream() {
            return new DataInputStream(new ByteArrayInputStream(body));
        }
    }

    // -----------------------------------------------------------------------------------------
    // Encoders
    // -----------------------------------------------------------------------------------------

    /** A decision the proxy took and the backend must apply. */
    public static byte[] effects(GateEnvelope envelope, GateDecision decision) {
        byte[] request = envelope.encode();
        byte[] verdict = decision.encode();
        return write(EFFECTS, out -> {
            out.writeInt(request.length);
            out.write(request);
            out.write(verdict);
        });
    }

    /** An event the backend captured. */
    public static byte[] event(GateEnvelope envelope) {
        byte[] request = envelope.encode();
        return write(EVENT, out -> out.write(request));
    }

    /** A menu to render. */
    public static byte[] menuOpen(GateMenu menu) {
        return write(MENU_OPEN, out -> {
            out.writeUTF(menu.id());
            out.writeUTF(menu.title());
            out.writeInt(menu.size());
            out.writeInt(menu.slots().size());
            for (GateMenu.Slot slot : menu.slots()) {
                out.writeInt(slot.index());
                out.writeUTF(slot.material());
                out.writeUTF(slot.name());
                out.writeInt(slot.lore().size());
                for (String line : slot.lore()) {
                    out.writeUTF(line);
                }
            }
        });
    }

    /** A click on a remotely opened menu. */
    public static byte[] menuClick(String menuId, int slot, String click) {
        return write(MENU_CLICK, out -> {
            out.writeUTF(menuId);
            out.writeInt(slot);
            out.writeUTF(click == null ? "LEFT" : click);
        });
    }

    /** Backend greeting. */
    public static byte[] hello(int protocol, String serverName) {
        return write(HELLO, out -> {
            out.writeInt(protocol);
            out.writeUTF(serverName == null ? "" : serverName);
        });
    }

    /** Asks the proxy where a player is. */
    public static byte[] whereIs(java.util.UUID player) {
        return write(WHERE_IS, out -> out.writeUTF(player.toString()));
    }

    /** Answers {@link #whereIs}. */
    public static byte[] atServer(java.util.UUID player, String serverName) {
        return write(AT_SERVER, out -> {
            out.writeUTF(player.toString());
            out.writeUTF(serverName == null ? "" : serverName);
        });
    }

    /** Backend asks proxy for the player's auth lock state. */
    public static byte[] authQuery(java.util.UUID player) {
        return write(AUTH_QUERY, out -> out.writeUTF(player.toString()));
    }

    // -----------------------------------------------------------------------------------------
    // Decoders
    // -----------------------------------------------------------------------------------------

    /**
     * Reads a frame.
     *
     * @throws IllegalArgumentException when the magic, the version or the length is wrong, which is
     *                                  what a foreign plugin writing on our channel looks like
     */
    public static Frame decode(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            throw new IllegalArgumentException("frame too short");
        }
        if (bytes.length > MAX_FRAME) {
            throw new IllegalArgumentException("frame of " + bytes.length + " bytes exceeds " + MAX_FRAME);
        }
        if (bytes[0] != MAGIC) {
            throw new IllegalArgumentException("bad magic");
        }
        if (bytes[1] != VERSION) {
            throw new IllegalArgumentException("unsupported bus version " + bytes[1]);
        }
        return new Frame(bytes[2], Arrays.copyOfRange(bytes, 3, bytes.length));
    }

    /** Decodes an {@link #EFFECTS} body. */
    public static RequestAndDecision effectsBody(Frame frame) {
        requireType(frame, EFFECTS);
        try (DataInputStream in = frame.stream()) {
            int length = in.readInt();
            if (length <= 0 || length > frame.body().length) {
                throw new IllegalArgumentException("bad envelope length " + length);
            }
            byte[] request = new byte[length];
            in.readFully(request);
            byte[] verdict = new byte[frame.body().length - 4 - length];
            in.readFully(verdict);
            return new RequestAndDecision(
                    GateEnvelope.decode(request),
                    GateDecision.decodeOrCancel(verdict));
        } catch (IOException failure) {
            throw new IllegalArgumentException("truncated effects frame", failure);
        }
    }

    /** Decodes an {@link #EVENT} body. */
    public static GateEnvelope eventBody(Frame frame) {
        requireType(frame, EVENT);
        return GateEnvelope.decode(frame.body());
    }

    /** Decodes a {@link #MENU_OPEN} body. */
    public static GateMenu menuBody(Frame frame) {
        requireType(frame, MENU_OPEN);
        try (DataInputStream in = frame.stream()) {
            String id = in.readUTF();
            String title = in.readUTF();
            int size = in.readInt();
            int count = in.readInt();
            if (count < 0 || count > GateMenu.MAX_SIZE) {
                throw new IllegalArgumentException("bad slot count " + count);
            }
            List<GateMenu.Slot> slots = new ArrayList<>(count);
            for (int index = 0; index < count; index++) {
                int slot = in.readInt();
                String material = in.readUTF();
                String name = in.readUTF();
                int loreLines = Math.max(0, in.readInt());
                List<String> lore = new ArrayList<>(loreLines);
                for (int line = 0; line < loreLines; line++) {
                    lore.add(in.readUTF());
                }
                slots.add(new GateMenu.Slot(slot, material, name, lore));
            }
            return new GateMenu(id, title, size, slots);
        } catch (IOException failure) {
            throw new IllegalArgumentException("truncated menu frame", failure);
        }
    }

    /** Decodes a {@link #MENU_CLICK} body. */
    public static Click menuClickBody(Frame frame) {
        requireType(frame, MENU_CLICK);
        try (DataInputStream in = frame.stream()) {
            return new Click(in.readUTF(), in.readInt(), in.readUTF());
        } catch (IOException failure) {
            throw new IllegalArgumentException("truncated click frame", failure);
        }
    }

    /** Decodes a {@link #HELLO} body. */
    public static Hello helloBody(Frame frame) {
        requireType(frame, HELLO);
        try (DataInputStream in = frame.stream()) {
            return new Hello(in.readInt(), in.readUTF());
        } catch (IOException failure) {
            throw new IllegalArgumentException("truncated hello frame", failure);
        }
    }

    /** Payload of {@link #EFFECTS}. */
    public record RequestAndDecision(GateEnvelope envelope, GateDecision decision) {
    }

    /** Payload of {@link #MENU_CLICK}. */
    public record Click(String menuId, int slot, String click) {
    }

    /** Payload of {@link #HELLO}. */
    public record Hello(int protocol, String serverName) {
    }

    private static void requireType(Frame frame, byte expected) {
        if (frame.type() != expected) {
            throw new IllegalArgumentException("expected frame type " + expected + ", got " + frame.type());
        }
    }

    private interface Body {
        void writeTo(DataOutputStream out) throws IOException;
    }

    private static byte[] write(byte type, Body body) {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream(64);
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeByte(MAGIC);
            out.writeByte(VERSION);
            out.writeByte(type);
            body.writeTo(out);
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
        byte[] frame = buffer.toByteArray();
        if (frame.length > MAX_FRAME) {
            throw new IllegalArgumentException("frame of " + frame.length + " bytes exceeds " + MAX_FRAME);
        }
        return frame;
    }

    /** {@code true} when a decode failure is a bug rather than a foreign message. */
    public static boolean isCodecFailure(Throwable failure) {
        return failure instanceof GateCodecException;
    }
}
