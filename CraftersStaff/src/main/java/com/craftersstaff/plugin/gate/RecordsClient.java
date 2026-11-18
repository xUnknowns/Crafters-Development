package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.objects.Report;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

/**
 * Asynchronous front end of the records domain.
 *
 * <p>Every call crosses the JNI bridge, which blocks until the query finishes. That is why the
 * client never evaluates on the caller's thread: it hands the envelope to the async scheduler
 * and returns a future. Callers that need to touch the server chain back onto the main thread
 * themselves, because this class owns no Bukkit state.</p>
 *
 * <p>Records effects are answers, not side actions, so they are consumed through
 * {@link StaffGate#exchange(GateEnvelope)}. Sending them through {@code dispatch} would push
 * data effects into {@code StaffActuator}, which would warn once per row.</p>
 */
public final class RecordsClient {

    private final Plugin plugin;
    private final StaffGate gate;
    private final AtomicLong sequence = new AtomicLong();

    private volatile StoreSettings settings;
    private volatile boolean ready;

    public RecordsClient(Plugin plugin, StaffGate gate) {
        this.plugin = plugin;
        this.gate = gate;
    }

    /**
     * Opens or replaces the pool. Runs on the caller's thread on purpose: it happens once during
     * enable, before any player can send a command, and the banner prints its answer.
     */
    public Reply configure(StoreSettings next) {
        this.settings = next;
        GateEnvelope sequenced = RecordsEnvelopes.storeConfig(next).at(sequence.incrementAndGet());
        Reply reply = new Reply(gate.exchange(sequenced));
        this.ready = reply.allowed();
        return reply;
    }

    /** Re-sends the last configuration, which is what a reload does. */
    public Reply reconfigure() {
        StoreSettings current = settings;
        if (current == null) {
            return new Reply(GateDecision.deny(0L, "records.store-config"));
        }
        return configure(current);
    }

    /** True once a {@link #configure(StoreSettings)} succeeded. */
    public boolean isReady() {
        return ready;
    }

    /** The credentials last forwarded, or {@code null} before enable. */
    public StoreSettings settings() {
        return settings;
    }

    /** Envelope evaluated off the main thread. Never throws: failures arrive as a failed future. */
    public CompletableFuture<Reply> send(GateEnvelope envelope) {
        GateEnvelope sequenced = envelope.at(sequence.incrementAndGet());
        CompletableFuture<Reply> future = new CompletableFuture<>();
        try {
            plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    future.complete(new Reply(gate.exchange(sequenced)));
                } catch (Throwable failure) {
                    future.completeExceptionally(failure);
                }
            });
        } catch (RuntimeException disabled) {
            future.completeExceptionally(new RecordsException(
                    "records.store-offline", "the plugin is shutting down"));
        }
        return future;
    }

    // -------------------------------------------------------------------------------------------
    // Reports
    // -------------------------------------------------------------------------------------------

    public CompletableFuture<Reply> submitReport(String reporter, String reported,
                                                 String category, String explanation) {
        return map(send(RecordsEnvelopes.reportSubmit(
                System.currentTimeMillis(), reporter, reported, category, explanation)));
    }

    public CompletableFuture<RecordsPage<Report>> reportPage(int page, Report.ReportStatus status,
                                                             String query) {
        return map(send(RecordsEnvelopes.reportList(page, RecordsWire.statusCode(status), query)),
                reply -> pageOf(reply, RecordsWire::toReport));
    }

    public CompletableFuture<Optional<Report>> findReport(UUID id) {
        return map(send(RecordsEnvelopes.reportGet(id)), reply ->
                RecordsWire.toReport(reply.require(GateWire.RecordsEffect.RECORD_INFO,
                        RecordsWire::info)));
    }

    public CompletableFuture<Reply> removeReport(UUID id) {
        return map(send(RecordsEnvelopes.reportRemove(id)));
    }

    public CompletableFuture<Reply> claimReport(UUID id, String staff) {
        return map(send(RecordsEnvelopes.reportClaim(System.currentTimeMillis(), id, staff)));
    }

    // -------------------------------------------------------------------------------------------
    // Notes
    // -------------------------------------------------------------------------------------------

    public CompletableFuture<Reply> submitNote(String target, String staff, String content) {
        return map(send(RecordsEnvelopes.noteSubmit(
                System.currentTimeMillis(), target, staff, content)));
    }

    public CompletableFuture<RecordsPage<Note>> notePage(int page, Note.NoteStatus status,
                                                         String query) {
        return map(send(RecordsEnvelopes.noteList(page, RecordsWire.statusCode(status), query)),
                reply -> pageOf(reply, RecordsWire::toNote));
    }

    public CompletableFuture<Optional<Note>> findNote(UUID id) {
        return map(send(RecordsEnvelopes.noteGet(id)), reply ->
                RecordsWire.toNote(reply.require(GateWire.RecordsEffect.RECORD_INFO,
                        RecordsWire::info)));
    }

    public CompletableFuture<Reply> removeNote(UUID id, String actor, boolean admin) {
        return map(send(RecordsEnvelopes.noteRemove(id, actor, admin)));
    }

    public CompletableFuture<Reply> setNoteStatus(UUID id, Note.NoteStatus status, String actor,
                                                  boolean admin) {
        return map(send(RecordsEnvelopes.noteStatus(System.currentTimeMillis(), id,
                RecordsWire.statusCode(status), actor, admin)));
    }

    public CompletableFuture<Reply> completeNote(UUID id, String actor, boolean admin) {
        return map(send(RecordsEnvelopes.noteComplete(System.currentTimeMillis(), id, actor, admin)));
    }

    /**
     * Hands an open case to {@code staff}, which is what {@code /note accept} confirms. The core
     * checks that {@code actor} still owns the note and reopens it as {@code IN PROGRESS}.
     */
    public CompletableFuture<Reply> assignNote(UUID id, String staff, String actor, boolean admin) {
        return map(send(RecordsEnvelopes.noteAssign(id, staff, actor, admin)));
    }

    /**
     * Completed notes of one player, ten per page.
     *
     * <p>Unlike the menu pages this one ships full detail rows: `/note info` prints the untrimmed
     * body and the date the case was closed, which a list row does not carry.</p>
     */
    public CompletableFuture<RecordsPage<Note>> noteHistory(String target, int page) {
        return map(send(RecordsEnvelopes.noteHistory(target, page)), reply -> {
            RecordsWire.PageHeader header = reply.require(GateWire.RecordsEffect.RECORDS_PAGE,
                    RecordsWire::page);
            List<Note> items = new ArrayList<>();
            for (GateEffect effect : reply.effects(GateWire.RecordsEffect.RECORD_INFO)) {
                RecordsWire.toNote(RecordsWire.info(effect)).ifPresent(items::add);
            }
            return new RecordsPage<>(header, List.copyOf(items));
        });
    }

    // -------------------------------------------------------------------------------------------
    // Pages and rows
    // -------------------------------------------------------------------------------------------

    /** One page plus its header, both decoded from the same decision. */
    public record RecordsPage<T>(RecordsWire.PageHeader header, List<T> items) {

        public int page() {
            return header.page();
        }

        public int totalPages() {
            return header.totalPages();
        }

        public int totalItems() {
            return header.totalItems();
        }

        public int pageSize() {
            return header.pageSize();
        }

        public boolean isEmpty() {
            return items.isEmpty();
        }
    }

    private <T> RecordsPage<T> pageOf(Reply reply, Function<RecordsWire.Entry, T> mapper) {
        RecordsWire.PageHeader header = reply.require(GateWire.RecordsEffect.RECORDS_PAGE,
                RecordsWire::page);
        List<T> items = new ArrayList<>();
        for (GateEffect effect : reply.effects(GateWire.RecordsEffect.RECORD_ENTRY)) {
            items.add(mapper.apply(RecordsWire.entry(effect)));
        }
        return new RecordsPage<>(header, List.copyOf(items));
    }

    // -------------------------------------------------------------------------------------------
    // Audit log and persisted state
    // -------------------------------------------------------------------------------------------

    public CompletableFuture<Void> logAction(UUID uuid, String name, String action,
                                             String details) {
        return discard(send(RecordsEnvelopes.logAction(System.currentTimeMillis(), uuid, name,
                action, details)));
    }

    public CompletableFuture<RecordsWire.PlayerState> loadState(UUID uuid) {
        return map(send(RecordsEnvelopes.stateLoad(uuid)), reply ->
                reply.require(GateWire.RecordsEffect.PLAYER_STATE, RecordsWire::playerState));
    }

    public CompletableFuture<Void> saveState(UUID uuid, boolean staff, boolean vanish,
                                             boolean freeze, String server) {
        return discard(send(RecordsEnvelopes.stateSave(uuid, staff, vanish, freeze, server)));
    }

    /** Drops audit lines older than {@code cutoff}; resolves with the number removed. */
    public CompletableFuture<Integer> purgeLogs(long cutoff) {
        return map(send(RecordsEnvelopes.logsPurge(cutoff)), reply ->
                (int) reply.require(GateWire.RecordsEffect.ACK, RecordsWire::ack).numeric());
    }

    public CompletableFuture<List<RecordsWire.LogLine>> logs(int limit, int offset) {
        return map(send(RecordsEnvelopes.logsList(limit, offset)), reply -> {
            List<RecordsWire.LogLine> lines = new ArrayList<>();
            for (GateEffect effect : reply.effects(GateWire.RecordsEffect.LOG_ENTRY)) {
                lines.add(RecordsWire.logLine(effect));
            }
            return List.copyOf(lines);
        });
    }

    public CompletableFuture<RecordsWire.Health> health() {
        return map(send(RecordsEnvelopes.storeHealth()), reply ->
                reply.require(GateWire.RecordsEffect.HEALTH, RecordsWire::health));
    }

    // -------------------------------------------------------------------------------------------
    // One-time migration
    // -------------------------------------------------------------------------------------------

    public CompletableFuture<Void> importReport(Report report) {
        return discard(send(RecordsEnvelopes.reportImport(report)));
    }

    public CompletableFuture<Void> importNote(Note note) {
        return discard(send(RecordsEnvelopes.noteImport(note)));
    }

    // -------------------------------------------------------------------------------------------
    // Reply
    // -------------------------------------------------------------------------------------------

    /**
     * One decoded decision.
     *
     * <p>{@link #require(int, Function)} is the strict accessor: it throws a
     * {@link RecordsException} when the decision was denied or when the expected effect is
     * missing, so a caller never has to check both a verdict and a payload.</p>
     */
    public record Reply(GateDecision decision) {

        public boolean allowed() {
            return decision.allowed();
        }

        /** Rejection code, or a transport code when the bridge itself failed. */
        public String code() {
            String reason = decision.reason();
            return reason == null || reason.isEmpty() ? "records.unknown" : reason;
        }

        /** Detail carried by the failure effect, or an empty string. */
        public String detail() {
            for (GateEffect effect : decision.effects()) {
                if (effect.kind() == GateWire.RecordsEffect.FAILURE) {
                    try {
                        return RecordsWire.textAt(effect, 1);
                    } catch (RecordsException ignored) {
                        return "";
                    }
                }
            }
            return "";
        }

        public RecordsException toException() {
            return new RecordsException(code(), detail());
        }

        /** Throws when the core did not allow the operation. */
        public Reply requireAllowed() {
            if (!allowed()) {
                throw toException();
            }
            return this;
        }

        public List<GateEffect> effects(int kind) {
            List<GateEffect> matches = new ArrayList<>();
            for (GateEffect effect : decision.effects()) {
                if (effect.kind() == kind) {
                    matches.add(effect);
                }
            }
            return List.copyOf(matches);
        }

        public boolean has(int kind) {
            for (GateEffect effect : decision.effects()) {
                if (effect.kind() == kind) {
                    return true;
                }
            }
            return false;
        }

        /** First effect of {@code kind}, decoded, or a malformed-effect exception. */
        public <T> T require(int kind, Function<GateEffect, T> decoder) {
            requireAllowed();
            for (GateEffect effect : decision.effects()) {
                if (effect.kind() == kind) {
                    return decoder.apply(effect);
                }
            }
            throw new RecordsException(RecordsException.MALFORMED,
                    String.format("the answer carries no effect 0x%04x", kind));
        }
    }

    private CompletableFuture<Reply> map(CompletableFuture<Reply> future) {
        return future.thenApply(reply -> {
            reply.requireAllowed();
            return reply;
        });
    }

    /** For writes whose answer the caller does not read: it only has to have succeeded. */
    private CompletableFuture<Void> discard(CompletableFuture<Reply> future) {
        return map(future).thenApply(reply -> null);
    }

    private <T> CompletableFuture<T> map(CompletableFuture<Reply> future,
                                         Function<Reply, T> decoder) {
        return future.thenApply(reply -> decoder.apply(reply.requireAllowed()));
    }
}
