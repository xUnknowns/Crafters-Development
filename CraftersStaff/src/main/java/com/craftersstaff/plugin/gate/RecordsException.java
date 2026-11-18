package com.craftersstaff.plugin.gate;

/**
 * A records operation the core refused, or an answer this build could not decode.
 *
 * <p>Diagnosis stays out of here on purpose: the {@link #code()} is stable and mapped to a
 * {@code messages.yml} entry, while {@link #detail()} carries whatever the core or the decoder
 * added. Nothing in the plugin prints a bare stack trace for a rejected write, because a
 * rejected write is normal operation: a player reported itself, a report is under investigation,
 * a note was already closed.</p>
 */
public final class RecordsException extends RuntimeException {

    /** Code used when the core answers something this build cannot read. */
    public static final String MALFORMED = "gate.error.malformed_effect";

    private final String code;
    private final String detail;

    public RecordsException(String code, String detail) {
        super(code + (detail == null || detail.isEmpty() ? "" : ": " + detail));
        this.code = code == null || code.isEmpty() ? "records.unknown" : code;
        this.detail = detail == null ? "" : detail;
    }

    public RecordsException(String code, String detail, Throwable cause) {
        super(code + (detail == null || detail.isEmpty() ? "" : ": " + detail), cause);
        this.code = code == null || code.isEmpty() ? "records.unknown" : code;
        this.detail = detail == null ? "" : detail;
    }

    /** Stable rejection code, such as {@code records.self-report}. */
    public String code() {
        return code;
    }

    /** Human detail supplied by the core, possibly empty. */
    public String detail() {
        return detail;
    }

    /** True when the code came from the core rather than from the decoder. */
    public boolean isRejection() {
        return code.startsWith("records.");
    }
}
