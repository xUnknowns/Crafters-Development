package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.objects.Report;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Locks the decoding half of the records contract.
 *
 * <p>The effects are built here by hand instead of being produced by the core, because a
 * decoding bug must fail on a laptop and not on a server. Each layout matches the builder in
 * {@code records.rs}: {@code RECORD_ENTRY} has ten arguments, {@code RECORD_INFO} twelve, and a
 * missing row is one whose status is {@code -1}.</p>
 */
class RecordsWireTest {

    private static final UUID RECORD = UUID.fromString("3f2504e0-4f89-11d3-9a0c-0305e82c3302");
    private static final long CREATED = 1_700_000_000_000L;
    private static final long COMPLETED = 1_700_000_500_000L;

    private static GateEffect effect(int kind, GateArg... args) {
        return new GateEffect(kind, List.of(args));
    }

    private static GateEffect entry(int recordKind, int status, String body) {
        return effect(GateWire.RecordsEffect.RECORD_ENTRY,
                GateArg.of(recordKind), GateArg.text(RECORD.toString()), GateArg.of(7L),
                GateArg.text("Bob"), GateArg.text("Carol"), GateArg.text("cheating"),
                GateArg.text(body), GateArg.of(CREATED), GateArg.of(status),
                GateArg.text("Carol"));
    }

    private static GateEffect info(int recordKind, boolean found, int status, long completed,
                                   String body) {
        return effect(GateWire.RecordsEffect.RECORD_INFO,
                GateArg.of(recordKind), GateArg.of(found ? 1L : 0L), GateArg.text(RECORD.toString()),
                GateArg.of(7L), GateArg.of(CREATED), GateArg.of(status), GateArg.of(completed),
                GateArg.text("Bob"), GateArg.text("Carol"), GateArg.text("cheating"),
                GateArg.text(body), GateArg.text("Carol"));
    }

    // ---------------------------------------------------------------------------------------
    // Rows
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("A report row maps reporter, reported and category onto the report object")
    void reportRowKeepsItsFields() {
        Report report = RecordsWire.toReport(RecordsWire.entry(entry(GateWire.RecordKind.REPORT, 1, "flying")));

        assertEquals(RECORD, report.getId());
        assertEquals(7L, report.getNumericId());
        assertEquals("Bob", report.getReporterName());
        assertEquals("Carol", report.getReportedName());
        assertEquals("cheating", report.getCategory());
        assertEquals("flying", report.getExplanation());
        assertEquals(CREATED, report.getTimestamp());
        assertEquals(Report.ReportStatus.INVESTIGATING, report.getStatus());
        assertEquals("Carol", report.getStaffInCharge());
    }

    @Test
    @DisplayName("A note row carries no completion date, because a page has no room for it")
    void noteRowHasNoCompletionDate() {
        Note note = RecordsWire.toNote(RecordsWire.entry(entry(GateWire.RecordKind.NOTE, 2, "watch")));

        assertEquals("Bob", note.getTargetName());
        assertEquals("Carol", note.getStaffName());
        assertEquals("watch", note.getContent());
        assertEquals(Note.NoteStatus.COMPLETED, note.getStatus());
        assertEquals(0L, note.getCompletedAt(), "the detail query is the one that knows the date");
    }

    @Test
    @DisplayName("A detail row of an existing note keeps the untrimmed body and the completion date")
    void noteDetailCarriesTheCompletionDate() {
        Optional<Note> note = RecordsWire.toNote(
                RecordsWire.info(info(GateWire.RecordKind.NOTE, true, 2, COMPLETED, "watch the base")));

        assertTrue(note.isPresent());
        assertEquals("watch the base", note.get().getContent());
        assertEquals(COMPLETED, note.get().getCompletedAt());
        assertEquals(Note.NoteStatus.COMPLETED, note.get().getStatus());
    }

    @Test
    @DisplayName("A missing row decodes to an empty optional instead of a zeroed record")
    void missingRowIsEmpty() {
        assertTrue(RecordsWire.toReport(RecordsWire.info(info(GateWire.RecordKind.REPORT, false, -1, 0, ""))).isEmpty());
        assertTrue(RecordsWire.toNote(RecordsWire.info(info(GateWire.RecordKind.NOTE, false, -1, 0, ""))).isEmpty());
    }

    @Test
    @DisplayName("A row of the wrong kind is refused instead of being reinterpreted")
    void aRowOfTheWrongKindIsRefused() {
        RecordsWire.Entry wrongKind = RecordsWire.entry(entry(GateWire.RecordKind.NOTE, 0, "body"));

        assertThrows(RecordsException.class, () -> RecordsWire.toReport(wrongKind));
    }

    // ---------------------------------------------------------------------------------------
    // Headers, confirmations and the rest
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("The page header keeps the four numbers the menu prints")
    void pageHeaderKeepsItsFields() {
        GateEffect page = effect(GateWire.RecordsEffect.RECORDS_PAGE,
                GateArg.of(GateWire.RecordKind.REPORT), GateArg.of(2L), GateArg.of(5L),
                GateArg.of(130L), GateArg.of(28L));

        RecordsWire.PageHeader header = RecordsWire.page(page);

        assertEquals(GateWire.RecordKind.REPORT, header.kind());
        assertEquals(2, header.page());
        assertEquals(5, header.totalPages());
        assertEquals(130, header.totalItems());
        assertEquals(28, header.pageSize());
    }

    @Test
    @DisplayName("An acknowledgement is three arguments, and the optional fourth one is noticed")
    void ackNoticesTheOptionalArgument() {
        RecordsWire.Ack plain = RecordsWire.ack(effect(GateWire.RecordsEffect.ACK,
                GateArg.text("note.deleted"), GateArg.text(RECORD.toString()), GateArg.of(7L)));
        assertFalse(plain.hasExtra());
        assertEquals(7L, plain.numeric());

        RecordsWire.Ack completed = RecordsWire.ack(effect(GateWire.RecordsEffect.ACK,
                GateArg.text("note.completed"), GateArg.text(RECORD.toString()), GateArg.of(7L),
                GateArg.of(COMPLETED)));
        assertTrue(completed.hasExtra());
        assertEquals(COMPLETED, completed.extra());
    }

    @Test
    @DisplayName("The persisted state keeps the three flags and the server")
    void playerStateKeepsItsFields() {
        RecordsWire.PlayerState state = RecordsWire.playerState(effect(
                GateWire.RecordsEffect.PLAYER_STATE, GateArg.of(1L), GateArg.of(1L), GateArg.of(0L),
                GateArg.of(1L), GateArg.text("survival-1")));

        assertTrue(state.found());
        assertTrue(state.staff());
        assertFalse(state.vanish());
        assertTrue(state.freeze());
        assertEquals("survival-1", state.server());
    }

    @Test
    @DisplayName("An audit line keeps the id, the actor, the action and the date")
    void logLineKeepsItsFields() {
        RecordsWire.LogLine line = RecordsWire.logLine(effect(GateWire.RecordsEffect.LOG_ENTRY,
                GateArg.of(12L), GateArg.text(RECORD.toString()), GateArg.text("Carol"),
                GateArg.text("NOTE_ADD"), GateArg.text("Added note #7"), GateArg.of(CREATED)));

        assertEquals(12L, line.id());
        assertEquals(RECORD, line.uuid());
        assertEquals("Carol", line.name());
        assertEquals("NOTE_ADD", line.action());
        assertEquals("Added note #7", line.details());
        assertEquals(CREATED, line.created());
    }

    @Test
    @DisplayName("The health answer names the backend the core opened")
    void healthNamesTheBackend() {
        RecordsWire.Health health = RecordsWire.health(effect(GateWire.RecordsEffect.HEALTH,
                GateArg.of(1L), GateArg.of(GateWire.RecordsBackend.SQLITE), GateArg.text("sqlite:database.db")));

        assertTrue(health.ready());
        assertEquals(GateWire.RecordsBackend.SQLITE, health.backend());
        assertEquals("sqlite:database.db", health.detail());
    }

    @Test
    @DisplayName("An effect with the wrong number of arguments is refused, never half-read")
    void shortEffectsAreRefused() {
        GateEffect truncated = effect(GateWire.RecordsEffect.RECORD_ENTRY,
                GateArg.of(GateWire.RecordKind.REPORT), GateArg.text(RECORD.toString()));

        assertThrows(RecordsException.class, () -> RecordsWire.entry(truncated));
    }

    // ---------------------------------------------------------------------------------------
    // Reply
    // ---------------------------------------------------------------------------------------

    @Test
    @DisplayName("A denied answer carries the code and the detail the command maps to a message")
    void aDeniedReplyCarriesTheReason() {
        GateDecision denied = GateDecision.deny(3L, "records.already-investigating")
                .with(effect(GateWire.RecordsEffect.FAILURE,
                        GateArg.text("records.already-investigating"), GateArg.text("Carol")));

        RecordsClient.Reply reply = new RecordsClient.Reply(denied);

        assertFalse(reply.allowed());
        assertEquals("records.already-investigating", reply.code());
        assertEquals("Carol", reply.detail());
        assertEquals("records.already-investigating", reply.toException().code());
        assertTrue(reply.toException().isRejection());
        assertThrows(RecordsException.class, reply::requireAllowed);
        assertThrows(RecordsException.class,
                () -> reply.require(GateWire.RecordsEffect.ACK, RecordsWire::ack));
    }

    @Test
    @DisplayName("An allowed answer without the promised effect is a protocol error")
    void aMissingEffectIsAProtocolError() {
        RecordsClient.Reply reply = new RecordsClient.Reply(GateDecision.allow(1L));

        RecordsException failure = assertThrows(RecordsException.class,
                () -> reply.require(GateWire.RecordsEffect.RECORDS_PAGE, RecordsWire::page));
        assertEquals(RecordsException.MALFORMED, failure.code());
    }

    @Test
    @DisplayName("An allowed answer exposes the effects a page needs")
    void anAllowedReplyExposesItsEffects() {
        GateDecision allowed = GateDecision.allow(1L)
                .with(effect(GateWire.RecordsEffect.RECORDS_PAGE, GateArg.of(GateWire.RecordKind.REPORT),
                        GateArg.of(0L), GateArg.of(1L), GateArg.of(1L), GateArg.of(28L)))
                .with(entry(GateWire.RecordKind.REPORT, 0, "flying"));

        RecordsClient.Reply reply = new RecordsClient.Reply(allowed);

        assertTrue(reply.has(GateWire.RecordsEffect.RECORD_ENTRY));
        assertEquals(1, reply.effects(GateWire.RecordsEffect.RECORD_ENTRY).size());
        assertEquals(0, reply.effects(GateWire.RecordsEffect.RECORD_INFO).size());
        assertEquals(0, reply.require(GateWire.RecordsEffect.RECORDS_PAGE, RecordsWire::page).page());
    }

    @Test
    @DisplayName("A transport code is reported as-is when the core never answered")
    void aTransportCodeSurvives() {
        RecordsClient.Reply reply = new RecordsClient.Reply(GateDecision.cancel(0L, "records.store-offline"));

        assertEquals("records.store-offline", reply.code());
        assertNull(reply.decision().verdict() == GateDecision.Verdict.ALLOW ? "allowed" : null);
        assertFalse(reply.allowed());
    }
}
