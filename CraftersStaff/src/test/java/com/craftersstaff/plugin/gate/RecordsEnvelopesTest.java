package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.objects.Report;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks the argument order of the records envelopes.
 *
 * <p>Every kind appears twice - once in {@link RecordsEnvelopes} and once in
 * {@code gate-store/src/events.rs} - and the compiler sees neither side of that pair. A swapped
 * argument is invisible until production, where it turns a page number into a status filter or a
 * note body into a player name. These assertions are the only guard the Java half has.</p>
 */
class RecordsEnvelopesTest {

    private static final UUID RECORD = UUID.fromString("3f2504e0-4f89-11d3-9a0c-0305e82c3302");
    private static final UUID PLAYER = UUID.fromString("11111111-2222-3333-4444-555555555555");
    private static final UUID ZERO = new UUID(0L, 0L);
    private static final long NOW = 1_700_000_000_123L;

    private static long longAt(GateEnvelope envelope, int index) {
        return ((GateArg.LongValue) envelope.args().get(index)).value();
    }

    private static String textAt(GateEnvelope envelope, int index) {
        return ((GateArg.Text) envelope.args().get(index)).value();
    }

    // ---------------------------------------------------------------------------------------
    // Store
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("STORE_CONFIG forwards the eight credentials config.yml produced")
    void storeConfigKeepsTheWireOrder() {
        StoreSettings settings = new StoreSettings(
                GateWire.RecordsBackend.MYSQL, "db.local", 3307, "crafters",
                "staff", "s3cret", true, Path.of("data", "database.db"));

        GateEnvelope envelope = RecordsEnvelopes.storeConfig(settings);

        assertEquals(GateWire.RecordsEvent.STORE_CONFIG, envelope.kind());
        assertEquals(ZERO, envelope.subject(), "configuration is not about one record");
        assertEquals(8, envelope.args().size());

        assertEquals(GateWire.RecordsBackend.MYSQL, longAt(envelope, 0));
        assertEquals("db.local", textAt(envelope, 1));
        assertEquals(3307L, longAt(envelope, 2));
        assertEquals("crafters", textAt(envelope, 3));
        assertEquals("staff", textAt(envelope, 4));
        assertEquals("s3cret", textAt(envelope, 5));
        assertEquals(1L, longAt(envelope, 6));
        assertTrue(textAt(envelope, 7).endsWith("database.db"), "the SQLite file travels as a path");
    }

    @Test
    @DisplayName("STORE_HEALTH asks for the pool state without arguments")
    void healthHasNoPayload() {
        assertTrue(RecordsEnvelopes.storeHealth().args().isEmpty());
        assertEquals(GateWire.RecordsEvent.STORE_HEALTH, RecordsEnvelopes.storeHealth().kind());
    }

    // ---------------------------------------------------------------------------------------
    // Reports
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("REPORT_SUBMIT carries the clock first, then the four texts")
    void reportSubmitKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.reportSubmit(
                NOW, "Alex", "Bob", "cheating", "flying");

        assertEquals(GateWire.RecordsEvent.REPORT_SUBMIT, envelope.kind());
        assertEquals(5, envelope.args().size());
        assertEquals(NOW, longAt(envelope, 0), "the core has no clock of its own");
        assertEquals("Alex", textAt(envelope, 1));
        assertEquals("Bob", textAt(envelope, 2));
        assertEquals("cheating", textAt(envelope, 3));
        assertEquals("flying", textAt(envelope, 4));
    }

    @Test
    @DisplayName("REPORT_LIST sends page, status, query - in that order")
    void reportListKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.reportList(3, 1, "bob");

        assertEquals(GateWire.RecordsEvent.REPORT_LIST, envelope.kind());
        assertEquals(3L, longAt(envelope, 0));
        assertEquals(1L, longAt(envelope, 1));
        assertEquals("bob", textAt(envelope, 2));
    }

    @Test
    @DisplayName("REPORT_CLAIM sends the clock, the id and the staff member")
    void reportClaimKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.reportClaim(NOW, RECORD, "Carol");

        assertEquals(GateWire.RecordsEvent.REPORT_CLAIM, envelope.kind());
        assertEquals(NOW, longAt(envelope, 0));
        assertEquals(RECORD.toString(), textAt(envelope, 1));
        assertEquals("Carol", textAt(envelope, 2));
    }

    @Test
    @DisplayName("REPORT_GET and REPORT_REMOVE send the canonical id only")
    void reportReadsCarryTheId() {
        assertEquals(RECORD.toString(), textAt(RecordsEnvelopes.reportGet(RECORD), 0));
        assertEquals(GateWire.RecordsEvent.REPORT_REMOVE, RecordsEnvelopes.reportRemove(RECORD).kind());
        assertEquals(1, RecordsEnvelopes.reportRemove(RECORD).args().size());
    }

    // ---------------------------------------------------------------------------------------
    // Notes
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("NOTE_SUBMIT carries the clock, then target, staff and content")
    void noteSubmitKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.noteSubmit(NOW, "Bob", "Carol", "watch the base");

        assertEquals(GateWire.RecordsEvent.NOTE_SUBMIT, envelope.kind());
        assertEquals(4, envelope.args().size());
        assertEquals(NOW, longAt(envelope, 0));
        assertEquals("Bob", textAt(envelope, 1));
        assertEquals("Carol", textAt(envelope, 2));
        assertEquals("watch the base", textAt(envelope, 3));
    }

    @Test
    @DisplayName("NOTE_REMOVE sends id, actor, admin; NOTE_HISTORY sends target and page")
    void noteReadsKeepTheWireOrder() {
        GateEnvelope remove = RecordsEnvelopes.noteRemove(RECORD, "Carol", true);
        assertEquals(GateWire.RecordsEvent.NOTE_REMOVE, remove.kind());
        assertEquals(RECORD.toString(), textAt(remove, 0));
        assertEquals("Carol", textAt(remove, 1));
        assertEquals(1L, longAt(remove, 2));

        GateEnvelope history = RecordsEnvelopes.noteHistory("Bob", 2);
        assertEquals(GateWire.RecordsEvent.NOTE_HISTORY, history.kind());
        assertEquals("Bob", textAt(history, 0));
        assertEquals(2L, longAt(history, 1));
    }

    @Test
    @DisplayName("NOTE_STATUS sends now, id, status, actor and admin")
    void noteStatusKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.noteStatus(NOW, RECORD, 2, "Carol", false);

        assertEquals(GateWire.RecordsEvent.NOTE_STATUS, envelope.kind());
        assertEquals(5, envelope.args().size());
        assertEquals(NOW, longAt(envelope, 0));
        assertEquals(RECORD.toString(), textAt(envelope, 1));
        assertEquals(2L, longAt(envelope, 2), "the status code travels as a number");
        assertEquals("Carol", textAt(envelope, 3));
        assertEquals(0L, longAt(envelope, 4));
    }

    @Test
    @DisplayName("NOTE_COMPLETE sends now, id, actor and admin")
    void noteCompleteKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.noteComplete(NOW, RECORD, "Carol", true);

        assertEquals(GateWire.RecordsEvent.NOTE_COMPLETE, envelope.kind());
        assertEquals(4, envelope.args().size());
        assertEquals(NOW, longAt(envelope, 0));
        assertEquals(RECORD.toString(), textAt(envelope, 1));
        assertEquals("Carol", textAt(envelope, 2));
        assertEquals(1L, longAt(envelope, 3));
    }

    @Test
    @DisplayName("NOTE_ASSIGN sends id, the new owner, the actor and admin")
    void noteAssignKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.noteAssign(RECORD, "Dave", "Carol", false);

        assertEquals(GateWire.RecordsEvent.NOTE_ASSIGN, envelope.kind());
        assertEquals(4, envelope.args().size());
        assertEquals(RECORD.toString(), textAt(envelope, 0));
        assertEquals("Dave", textAt(envelope, 1), "the new owner, not the actor");
        assertEquals("Carol", textAt(envelope, 2));
        assertEquals(0L, longAt(envelope, 3));
    }

    // ---------------------------------------------------------------------------------------
    // Audit log and persisted state
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("LOG_ACTION sends the clock, the uuid, the name, the action and the details")
    void logActionKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.logAction(
                NOW, PLAYER, "Carol", "NOTE_ADD", "Added note #7");

        assertEquals(GateWire.RecordsEvent.LOG_ACTION, envelope.kind());
        assertEquals(5, envelope.args().size());
        assertEquals(NOW, longAt(envelope, 0));
        assertEquals(PLAYER.toString(), textAt(envelope, 1));
        assertEquals("Carol", textAt(envelope, 2));
        assertEquals("NOTE_ADD", textAt(envelope, 3));
        assertEquals("Added note #7", textAt(envelope, 4));
    }

    @Test
    @DisplayName("STATE_SAVE sends the uuid, the three flags and the server name")
    void stateSaveKeepsTheWireOrder() {
        GateEnvelope envelope = RecordsEnvelopes.stateSave(PLAYER, true, false, true, "survival-1");

        assertEquals(GateWire.RecordsEvent.STATE_SAVE, envelope.kind());
        assertEquals(5, envelope.args().size());
        assertEquals(PLAYER.toString(), textAt(envelope, 0));
        assertEquals(1L, longAt(envelope, 1));
        assertEquals(0L, longAt(envelope, 2));
        assertEquals(1L, longAt(envelope, 3));
        assertEquals("survival-1", textAt(envelope, 4));
    }

    @Test
    @DisplayName("LOGS_PURGE sends the cutoff and LOGS_LIST sends limit and offset")
    void logPagesKeepTheWireOrder() {
        GateEnvelope purge = RecordsEnvelopes.logsPurge(NOW);
        assertEquals(GateWire.RecordsEvent.LOGS_PURGE, purge.kind());
        assertEquals(NOW, longAt(purge, 0));

        GateEnvelope list = RecordsEnvelopes.logsList(10, 20);
        assertEquals(GateWire.RecordsEvent.LOGS_LIST, list.kind());
        assertEquals(10L, longAt(list, 0), "the limit comes first");
        assertEquals(20L, longAt(list, 1));
    }

    // ---------------------------------------------------------------------------------------
    // Migration
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("REPORT_IMPORT and NOTE_IMPORT send every column the YAML row had")
    void importsCarryTheWholeRow() {
        Report report = new Report(RECORD, 7L, "Alex", "Bob", "cheating", "flying",
                1_600_000_000_000L, Report.ReportStatus.INVESTIGATING, "Carol");
        GateEnvelope importedReport = RecordsEnvelopes.reportImport(report);

        assertEquals(GateWire.RecordsEvent.REPORT_IMPORT, importedReport.kind());
        assertEquals(9, importedReport.args().size());
        assertEquals(RECORD.toString(), textAt(importedReport, 0));
        assertEquals(7L, longAt(importedReport, 1));
        assertEquals("Alex", textAt(importedReport, 2));
        assertEquals("Bob", textAt(importedReport, 3));
        assertEquals("cheating", textAt(importedReport, 4));
        assertEquals("flying", textAt(importedReport, 5));
        assertEquals(1_600_000_000_000L, longAt(importedReport, 6));
        assertEquals(1L, longAt(importedReport, 7), "PENDING is 0 and INVESTIGATING is 1");
        assertEquals("Carol", textAt(importedReport, 8));

        Note note = new Note(RECORD, 12L, "Bob", "Carol", "watch the base",
                1_600_000_000_000L, Note.NoteStatus.COMPLETED, 1_600_000_500_000L);
        GateEnvelope importedNote = RecordsEnvelopes.noteImport(note);

        assertEquals(GateWire.RecordsEvent.NOTE_IMPORT, importedNote.kind());
        assertEquals(8, importedNote.args().size());
        assertEquals("Bob", textAt(importedNote, 2));
        assertEquals("Carol", textAt(importedNote, 3));
        assertEquals("watch the base", textAt(importedNote, 4));
        assertEquals(2L, longAt(importedNote, 6), "COMPLETED is 2");
        assertEquals(1_600_000_500_000L, longAt(importedNote, 7), "the completion date survives");
    }

    // ---------------------------------------------------------------------------------------
    // Codec
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("A records envelope survives the wire codec with every argument intact")
    void recordsEnvelopesRoundTrip() {
        GateEnvelope original = RecordsEnvelopes.noteStatus(NOW, RECORD, 1, "Carol", true);

        GateEnvelope decoded = GateEnvelope.decode(original.at(9L).encode());

        assertEquals(original.kind(), decoded.kind());
        assertEquals(original.subject(), decoded.subject());
        assertEquals(original.args(), decoded.args());
        assertEquals(9L, decoded.seq());
    }
}
