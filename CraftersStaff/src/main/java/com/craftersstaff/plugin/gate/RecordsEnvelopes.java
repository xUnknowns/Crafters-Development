package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.objects.Report;

import java.util.UUID;

/**
 * Builders for every envelope the records domain sends.
 *
 * <p>Same rule as {@link StaffEnvelopes}: the argument order of each kind appears exactly once
 * here and once in {@code gate-store/src/events.rs}. A builder with the wrong order is a
 * database write against the wrong column, so the two files are reviewable side by side.</p>
 *
 * <p>These envelopes travel with {@code exchange} and never reach the actuator: their effects
 * are data, not side actions.</p>
 */
public final class RecordsEnvelopes {

    /** Records events are not about a player, so the subject is the neutral UUID. */
    private static final UUID NO_SUBJECT = new UUID(0L, 0L);

    private RecordsEnvelopes() {
        throw new AssertionError("No instances.");
    }

    /** Credentials read from {@code config.yml}. Answered with {@code HEALTH}. */
    public static GateEnvelope storeConfig(StoreSettings settings) {
        return base(GateWire.RecordsEvent.STORE_CONFIG)
                .with(GateArg.of(settings.backend()))
                .with(GateArg.text(settings.host()))
                .with(GateArg.of(settings.port()))
                .with(GateArg.text(settings.database()))
                .with(GateArg.text(settings.user()))
                .with(GateArg.text(settings.password()))
                .with(GateArg.of(settings.useSsl() ? 1 : 0))
                .with(GateArg.text(settings.sqlitePath().toString()));
    }

    public static GateEnvelope reportSubmit(long now, String reporter, String reported,
                                            String category, String explanation) {
        return base(GateWire.RecordsEvent.REPORT_SUBMIT)
                .with(GateArg.of(now))
                .with(GateArg.text(nonNull(reporter)))
                .with(GateArg.text(nonNull(reported)))
                .with(GateArg.text(nonNull(category)))
                .with(GateArg.text(nonNull(explanation)));
    }

    /** {@code status} is the raw code; {@code -1} asks for every status. */
    public static GateEnvelope reportList(int page, int status, String query) {
        return base(GateWire.RecordsEvent.REPORT_LIST)
                .with(GateArg.of(page))
                .with(GateArg.of(status))
                .with(GateArg.text(nonNull(query)));
    }

    public static GateEnvelope reportGet(UUID id) {
        return id(GateWire.RecordsEvent.REPORT_GET, id);
    }

    public static GateEnvelope reportRemove(UUID id) {
        return id(GateWire.RecordsEvent.REPORT_REMOVE, id);
    }

    public static GateEnvelope reportClaim(long now, UUID id, String staff) {
        return base(GateWire.RecordsEvent.REPORT_CLAIM)
                .with(GateArg.of(now))
                .with(GateArg.text(nonNull(id)))
                .with(GateArg.text(nonNull(staff)));
    }

    public static GateEnvelope noteSubmit(long now, String target, String staff, String content) {
        return base(GateWire.RecordsEvent.NOTE_SUBMIT)
                .with(GateArg.of(now))
                .with(GateArg.text(nonNull(target)))
                .with(GateArg.text(nonNull(staff)))
                .with(GateArg.text(nonNull(content)));
    }

    public static GateEnvelope noteList(int page, int status, String query) {
        return base(GateWire.RecordsEvent.NOTE_LIST)
                .with(GateArg.of(page))
                .with(GateArg.of(status))
                .with(GateArg.text(nonNull(query)));
    }

    public static GateEnvelope noteGet(UUID id) {
        return id(GateWire.RecordsEvent.NOTE_GET, id);
    }

    public static GateEnvelope noteRemove(UUID id, String actor, boolean admin) {
        return base(GateWire.RecordsEvent.NOTE_REMOVE)
                .with(GateArg.text(nonNull(id)))
                .with(GateArg.text(nonNull(actor)))
                .with(GateArg.of(admin ? 1 : 0));
    }

    public static GateEnvelope noteStatus(long now, UUID id, int status, String actor,
                                          boolean admin) {
        return base(GateWire.RecordsEvent.NOTE_STATUS)
                .with(GateArg.of(now))
                .with(GateArg.text(nonNull(id)))
                .with(GateArg.of(status))
                .with(GateArg.text(nonNull(actor)))
                .with(GateArg.of(admin ? 1 : 0));
    }

    public static GateEnvelope noteComplete(long now, UUID id, String actor, boolean admin) {
        return base(GateWire.RecordsEvent.NOTE_COMPLETE)
                .with(GateArg.of(now))
                .with(GateArg.text(nonNull(id)))
                .with(GateArg.text(nonNull(actor)))
                .with(GateArg.of(admin ? 1 : 0));
    }

    /** Completed notes of one player, ten per page. */
    public static GateEnvelope noteHistory(String target, int page) {
        return base(GateWire.RecordsEvent.NOTE_HISTORY)
                .with(GateArg.text(nonNull(target)))
                .with(GateArg.of(page));
    }

    /** Hands an open case to {@code staff}; this is what {@code /note accept} does. */
    public static GateEnvelope noteAssign(UUID id, String staff, String actor, boolean admin) {
        return base(GateWire.RecordsEvent.NOTE_ASSIGN)
                .with(GateArg.text(nonNull(id)))
                .with(GateArg.text(nonNull(staff)))
                .with(GateArg.text(nonNull(actor)))
                .with(GateArg.of(admin ? 1 : 0));
    }

    /** One-time import of a legacy {@code features.reports.yml} row. */
    public static GateEnvelope reportImport(Report report) {
        return base(GateWire.RecordsEvent.REPORT_IMPORT)
                .with(GateArg.text(report.getId().toString()))
                .with(GateArg.of(report.getNumericId()))
                .with(GateArg.text(nonNull(report.getReporterName())))
                .with(GateArg.text(nonNull(report.getReportedName())))
                .with(GateArg.text(nonNull(report.getCategory())))
                .with(GateArg.text(nonNull(report.getExplanation())))
                .with(GateArg.of(report.getTimestamp()))
                .with(GateArg.of(RecordsWire.statusCode(report.getStatus())))
                .with(GateArg.text(nonNull(report.getStaffInCharge())));
    }

    /** One-time import of a legacy {@code notes.yml} row. */
    public static GateEnvelope noteImport(Note note) {
        return base(GateWire.RecordsEvent.NOTE_IMPORT)
                .with(GateArg.text(note.getId().toString()))
                .with(GateArg.of(note.getNumericId()))
                .with(GateArg.text(nonNull(note.getTargetName())))
                .with(GateArg.text(nonNull(note.getStaffName())))
                .with(GateArg.text(nonNull(note.getContent())))
                .with(GateArg.of(note.getTimestamp()))
                .with(GateArg.of(RecordsWire.statusCode(note.getStatus())))
                .with(GateArg.of(note.getCompletedAt()));
    }

    public static GateEnvelope logAction(long now, UUID uuid, String name, String action,
                                         String details) {
        return base(GateWire.RecordsEvent.LOG_ACTION)
                .with(GateArg.of(now))
                .with(GateArg.text(nonNull(uuid)))
                .with(GateArg.text(nonNull(name)))
                .with(GateArg.text(nonNull(action)))
                .with(GateArg.text(nonNull(details)));
    }

    public static GateEnvelope stateLoad(UUID uuid) {
        return base(GateWire.RecordsEvent.STATE_LOAD).with(GateArg.text(nonNull(uuid)));
    }

    public static GateEnvelope stateSave(UUID uuid, boolean staff, boolean vanish, boolean freeze,
                                         String server) {
        return base(GateWire.RecordsEvent.STATE_SAVE)
                .with(GateArg.text(nonNull(uuid)))
                .with(GateArg.of(staff ? 1 : 0))
                .with(GateArg.of(vanish ? 1 : 0))
                .with(GateArg.of(freeze ? 1 : 0))
                .with(GateArg.text(nonNull(server)));
    }

    /** Drops audit lines older than {@code cutoff} (epoch millis). */
    public static GateEnvelope logsPurge(long cutoff) {
        return base(GateWire.RecordsEvent.LOGS_PURGE).with(GateArg.of(cutoff));
    }

    public static GateEnvelope logsList(int limit, int offset) {
        return base(GateWire.RecordsEvent.LOGS_LIST)
                .with(GateArg.of(limit))
                .with(GateArg.of(offset));
    }

    public static GateEnvelope storeHealth() {
        return base(GateWire.RecordsEvent.STORE_HEALTH);
    }

    private static GateEnvelope base(int kind) {
        return GateEnvelope.of(kind, NO_SUBJECT);
    }

    private static GateEnvelope id(int kind, UUID id) {
        return base(kind).with(GateArg.text(nonNull(id)));
    }

    private static String nonNull(UUID id) {
        return id == null ? "" : id.toString();
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }
}
