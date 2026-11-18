package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.objects.Report;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Decoders for the effects {@code gate-store} produces.
 *
 * <p>The argument layout of every effect is defined once in {@code records.rs} and asserted
 * there by its own tests. This class mirrors it and refuses anything else: a mismatch becomes a
 * {@link RecordsException} instead of an {@link IndexOutOfBoundsException} deep inside a menu
 * render, because the latter would take the main thread down with it.</p>
 */
public final class RecordsWire {

    private RecordsWire() {
        throw new AssertionError("No instances.");
    }

    /** Header of a menu page. */
    public record PageHeader(int kind, int page, int totalPages, int totalItems, int pageSize) {
    }

    /**
     * One row of a menu page: {@code kind, id, numeric, primary, secondary, tertiary, body,
     * created, status, staff}.
     *
     * <p>For a report {@code primary} is the reporter, {@code secondary} the reported player,
     * {@code tertiary} the category and {@code body} the trimmed explanation. For a note
     * {@code primary} is the target, {@code secondary} and {@code staff} the author,
     * {@code tertiary} is empty and {@code body} the trimmed content.</p>
     */
    public record Entry(int kind, UUID id, long numeric, String primary, String secondary,
                        String tertiary, String body, long created, int status, String staff) {
    }

    /**
     * Full record for a detail view: {@code kind, found, id, numeric, created, status,
     * completed, primary, secondary, tertiary, body, staff}.
     */
    public record Info(int kind, boolean found, UUID id, long numeric, long created, int status,
                       long completed, String primary, String secondary, String tertiary,
                       String body, String staff) {
    }

    /**
     * Write confirmation. {@code extra} is the new status for {@code note.status} and the
     * completion date for {@code note.completed}; {@code hasExtra} tells them apart. It is a
     * {@code long} because the completion date is a millisecond epoch and would not fit in an
     * {@code int}.
     */
    public record Ack(String key, UUID id, long numeric, long extra, boolean hasExtra) {
    }

    /** Persisted staff state read back on login. */
    public record PlayerState(boolean found, boolean staff, boolean vanish, boolean freeze,
                              String server) {
    }

    /** One audit line of {@code /staff log}. */
    public record LogLine(long id, UUID uuid, String name, String action, String details,
                          long created) {
    }

    /** Answer of {@code STORE_HEALTH} and of a successful {@code STORE_CONFIG}. */
    public record Health(boolean ready, int backend, String detail) {
    }

    public static PageHeader page(GateEffect effect) {
        expect(effect, GateWire.RecordsEffect.RECORDS_PAGE, 5);
        return new PageHeader(
                (int) longAt(effect, 0),
                (int) longAt(effect, 1),
                (int) longAt(effect, 2),
                (int) longAt(effect, 3),
                (int) longAt(effect, 4));
    }

    public static Entry entry(GateEffect effect) {
        expect(effect, GateWire.RecordsEffect.RECORD_ENTRY, 10);
        return new Entry(
                (int) longAt(effect, 0),
                uuidAt(effect, 1),
                longAt(effect, 2),
                textAt(effect, 3),
                textAt(effect, 4),
                textAt(effect, 5),
                textAt(effect, 6),
                longAt(effect, 7),
                (int) longAt(effect, 8),
                textAt(effect, 9));
    }

    public static Info info(GateEffect effect) {
        expect(effect, GateWire.RecordsEffect.RECORD_INFO, 12);
        return new Info(
                (int) longAt(effect, 0),
                flagAt(effect, 1),
                uuidAt(effect, 2),
                longAt(effect, 3),
                longAt(effect, 4),
                (int) longAt(effect, 5),
                longAt(effect, 6),
                textAt(effect, 7),
                textAt(effect, 8),
                textAt(effect, 9),
                textAt(effect, 10),
                textAt(effect, 11));
    }

    public static Ack ack(GateEffect effect) {
        if (effect.kind() != GateWire.RecordsEffect.ACK || effect.args().size() < 3) {
            throw malformed("expected an ACK of at least three arguments, got " + describe(effect));
        }
        boolean hasExtra = effect.args().size() >= 4;
        return new Ack(
                textAt(effect, 0),
                uuidAt(effect, 1),
                longAt(effect, 2),
                hasExtra ? longAt(effect, 3) : 0L,
                hasExtra);
    }

    public static PlayerState playerState(GateEffect effect) {
        expect(effect, GateWire.RecordsEffect.PLAYER_STATE, 5);
        return new PlayerState(
                flagAt(effect, 0),
                flagAt(effect, 1),
                flagAt(effect, 2),
                flagAt(effect, 3),
                textAt(effect, 4));
    }

    public static LogLine logLine(GateEffect effect) {
        expect(effect, GateWire.RecordsEffect.LOG_ENTRY, 6);
        return new LogLine(
                longAt(effect, 0),
                uuidAt(effect, 1),
                textAt(effect, 2),
                textAt(effect, 3),
                textAt(effect, 4),
                longAt(effect, 5));
    }

    public static Health health(GateEffect effect) {
        expect(effect, GateWire.RecordsEffect.HEALTH, 3);
        return new Health(flagAt(effect, 0), (int) longAt(effect, 1), textAt(effect, 2));
    }

    // -------------------------------------------------------------------------------------------
    // Domain objects
    // -------------------------------------------------------------------------------------------

    public static Report toReport(Entry entry) {
        requireKind(entry.kind(), GateWire.RecordKind.REPORT);
        return new Report(
                entry.id(),
                entry.numeric(),
                entry.primary(),
                entry.secondary(),
                entry.tertiary(),
                entry.body(),
                entry.created(),
                reportStatus(entry.status()),
                entry.staff());
    }

    public static Note toNote(Entry entry) {
        requireKind(entry.kind(), GateWire.RecordKind.NOTE);
        // A list row carries no completion date; the detail query does.
        return new Note(
                entry.id(),
                entry.numeric(),
                entry.primary(),
                entry.staff(),
                entry.body(),
                entry.created(),
                noteStatus(entry.status()),
                0L);
    }

    /** The full report behind a detail click, or empty when the row went away. */
    public static Optional<Report> toReport(Info info) {
        requireKind(info.kind(), GateWire.RecordKind.REPORT);
        if (!info.found()) {
            return Optional.empty();
        }
        return Optional.of(new Report(
                info.id(),
                info.numeric(),
                info.primary(),
                info.secondary(),
                info.tertiary(),
                info.body(),
                info.created(),
                reportStatus(info.status()),
                info.staff()));
    }

    /** The full note behind a detail click, or empty when the row went away. */
    public static Optional<Note> toNote(Info info) {
        requireKind(info.kind(), GateWire.RecordKind.NOTE);
        if (!info.found()) {
            return Optional.empty();
        }
        return Optional.of(new Note(
                info.id(),
                info.numeric(),
                info.primary(),
                info.staff(),
                info.body(),
                info.created(),
                noteStatus(info.status()),
                info.completed()));
    }

    /** Mirrors {@code records::ReportStatus}; anything unknown degrades to {@code PENDING}. */
    public static Report.ReportStatus reportStatus(int code) {
        return code == 1 ? Report.ReportStatus.INVESTIGATING : Report.ReportStatus.PENDING;
    }

    /** Mirrors {@code records::NoteStatus}; anything unknown degrades to {@code PENDING}. */
    public static Note.NoteStatus noteStatus(int code) {
        return switch (code) {
            case 1 -> Note.NoteStatus.IN_PROGRESS;
            case 2 -> Note.NoteStatus.COMPLETED;
            default -> Note.NoteStatus.PENDING;
        };
    }

    /** Code the core expects for a status filter; {@code -1} means every status. */
    public static int statusCode(Object status) {
        if (status == null) {
            return -1;
        }
        if (status instanceof Report.ReportStatus report) {
            return report == Report.ReportStatus.INVESTIGATING ? 1 : 0;
        }
        if (status instanceof Note.NoteStatus note) {
            return switch (note) {
                case IN_PROGRESS -> 1;
                case COMPLETED -> 2;
                case PENDING -> 0;
            };
        }
        return -1;
    }

    // -------------------------------------------------------------------------------------------
    // Argument access
    // -------------------------------------------------------------------------------------------

    static long longAt(GateEffect effect, int index) {
        GateArg arg = argAt(effect, index);
        if (arg instanceof GateArg.LongValue value) {
            return value.value();
        }
        throw malformed("argument " + index + " of effect " + hex(effect.kind()) + " is not an int");
    }

    static boolean flagAt(GateEffect effect, int index) {
        return longAt(effect, index) != 0;
    }

    static String textAt(GateEffect effect, int index) {
        GateArg arg = argAt(effect, index);
        if (arg instanceof GateArg.Text value) {
            return value.value();
        }
        throw malformed("argument " + index + " of effect " + hex(effect.kind()) + " is not text");
    }

    /** The row id, which is always a canonical UUID on the wire. */
    static UUID uuidAt(GateEffect effect, int index) {
        String value = textAt(effect, index);
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException failure) {
            throw malformed("argument " + index + " of effect " + hex(effect.kind())
                    + " is not a UUID: " + value);
        }
    }

    private static GateArg argAt(GateEffect effect, int index) {
        List<GateArg> args = effect.args();
        if (index >= args.size()) {
            throw malformed("effect " + hex(effect.kind()) + " carries " + args.size()
                    + " arguments, expected at least " + (index + 1));
        }
        return args.get(index);
    }

    private static void expect(GateEffect effect, int kind, int arguments) {
        Objects.requireNonNull(effect, "effect");
        if (effect.kind() != kind) {
            throw malformed("expected effect " + hex(kind) + ", got " + hex(effect.kind()));
        }
        int count = effect.args().size();
        if (count != arguments) {
            throw malformed("effect " + hex(kind) + " carries " + count
                    + " arguments, the contract says " + arguments);
        }
    }

    private static void requireKind(int actual, int expected) {
        if (actual != expected) {
            throw malformed("row of kind " + actual + " cannot be read as kind " + expected);
        }
    }

    private static String describe(GateEffect effect) {
        return hex(effect.kind()) + " with " + effect.args().size() + " arguments";
    }

    private static String hex(int kind) {
        return String.format("0x%04x", kind);
    }

    private static RecordsException malformed(String detail) {
        return new RecordsException(RecordsException.MALFORMED, detail);
    }
}
