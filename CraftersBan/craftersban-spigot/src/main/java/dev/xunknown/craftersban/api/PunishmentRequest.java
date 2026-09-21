package dev.xunknown.craftersban.api;

import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.Objects;

/**
 * Immutable punishment request built via the {@link Builder} pattern.
 *
 * <p>Construct using {@link PunishmentRequest#builder()} and chain setters
 * before calling {@link Builder#build()}.
 *
 * <pre>{@code
 * PunishmentRequest req = PunishmentRequest.builder()
 *     .target(uuid)
 *     .executor(staffUuid)
 *     .type(PunishmentType.BAN)
 *     .duration(7 * 24 * 60 * 60 * 1000L)  // 7 days in ms
 *     .reason("Hacking - Killaura")
 *     .silent(false)
 *     .build();
 * }</pre>
 */
public final class PunishmentRequest {

    // ── Fields (all immutable after build()) ─────────────────────────────────
    private final java.util.UUID targetUuid;
    private final String         targetName;   // optional — resolved internally if null
    private final java.util.UUID executorUuid; // null = CONSOLE
    private final String         executorName;
    private final PunishmentType type;
    private final long           duration;     // ms; -1 = permanent
    private final String         reason;
    private final boolean        silent;
    private final String         server;       // null = resolved from config
    private final long           startDate;    // timestamp of when punishment starts

    private PunishmentRequest(Builder b) {
        this.targetUuid    = Objects.requireNonNull(b.targetUuid,    "target UUID must not be null");
        this.targetName    = b.targetName;
        this.executorUuid  = b.executorUuid;
        this.executorName  = b.executorName != null ? b.executorName : "CONSOLE";
        this.type          = Objects.requireNonNull(b.type,          "punishment type must not be null");
        this.duration      = b.duration;
        this.reason        = b.reason != null ? b.reason : "No reason provided";
        this.silent        = b.silent;
        this.server        = b.server;
        this.startDate     = b.startDate;
    }

    // ── Getters ───────────────────────────────────────────────────────────────

    /** The UUID of the player being punished. */
    public java.util.UUID getTargetUuid()   { return targetUuid; }

    /** Optional pre-resolved name of the target. May be {@code null}. */
    public String getTargetName()           { return targetName; }

    /**
     * The UUID of the staff member issuing the punishment.
     * {@code null} indicates the punishment was issued by CONSOLE.
     */
    public java.util.UUID getExecutorUuid() { return executorUuid; }

    /** Display name of the executor. Never {@code null} — defaults to {@code "CONSOLE"}. */
    public String getExecutorName()         { return executorName; }

    /** The type of punishment to apply. */
    public PunishmentType getType()         { return type; }

    /**
     * The punishment duration in <strong>milliseconds</strong>.
     * A value of {@code -1} means permanent.
     */
    public long getDuration()               { return duration; }

    /** Returns {@code true} if the duration is permanent ({@code -1}). */
    public boolean isPermanent()            { return duration == -1L; }

    /** The human-readable punishment reason. Never {@code null}. */
    public String getReason()               { return reason; }

    /** Whether the punishment should be hidden from non-staff players. */
    public boolean isSilent()               { return silent; }

    /** The server name to record in the punishment. If {@code null}, the
     * implementation will use the value from {@code config.yml#server-name}.
     */
    public String getServer()               { return server; }

    /** The retroactive start date of the punishment (defaults to current time). */
    public long getStartDate()              { return startDate; }

    // ── Factory ───────────────────────────────────────────────────────────────

    /** Creates a fresh {@link Builder} for constructing a {@code PunishmentRequest}. */
    public static Builder builder() {
        return new Builder();
    }

    // ── Builder ───────────────────────────────────────────────────────────────

    public static final class Builder {

        private java.util.UUID targetUuid;
        private String         targetName;
        private java.util.UUID executorUuid;
        private String         executorName;
        private PunishmentType type;
        private long           duration  = -1L;  // permanent by default
        private String         reason;
        private boolean        silent    = false;
        private String         server;
        private long           startDate = System.currentTimeMillis();

        private Builder() {}

        /** <strong>Required.</strong> UUID of the player to punish. */
        public Builder target(java.util.UUID targetUuid) {
            this.targetUuid = targetUuid;
            return this;
        }

        /** Optional pre-resolved player name (avoids an extra DB lookup). */
        public Builder targetName(String name) {
            this.targetName = name;
            return this;
        }

        /**
         * UUID of the staff member issuing the punishment.
         * Pass {@code null} for CONSOLE actions.
         */
        public Builder executor(java.util.UUID executorUuid) {
            this.executorUuid = executorUuid;
            return this;
        }

        /** Display name shown in notifications and history. */
        public Builder executorName(String name) {
            this.executorName = name;
            return this;
        }

        /** <strong>Required.</strong> The type of punishment. */
        public Builder type(PunishmentType type) {
            this.type = type;
            return this;
        }

        /**
         * Duration of the punishment in <strong>milliseconds</strong>.
         * Use {@code -1} for a permanent punishment (the default).
         */
        public Builder duration(long millis) {
            this.duration = millis;
            return this;
        }

        /** Shorthand for a permanent punishment (duration = {@code -1}). */
        public Builder permanent() {
            this.duration = -1L;
            return this;
        }

        /** The human-readable reason for the punishment. */
        public Builder reason(String reason) {
            this.reason = reason;
            return this;
        }

        /**
         * If {@code true}, the punishment notification is hidden from
         * non-staff players (only staff with {@code craftersban.notify} see it).
         */
        public Builder silent(boolean silent) {
            this.silent = silent;
            return this;
        }

        /**
         * Override the server name recorded in the punishment.
         * If not set, the plugin reads from {@code config.yml}.
         */
        public Builder server(String server) {
            this.server = server;
            return this;
        }

        /**
         * Override the start date of the punishment (retroactive bans).
         * @param millis UNIX timestamp in milliseconds
         */
        public Builder startDate(long millis) {
            this.startDate = millis;
            return this;
        }

        /**
         * Validates and builds the immutable {@link PunishmentRequest}.
         *
         * @throws NullPointerException if {@code target} or {@code type} was not set
         */
        public PunishmentRequest build() {
            return new PunishmentRequest(this);
        }
    }

    @Override
    public String toString() {
        return "PunishmentRequest{"
            + "type=" + type
            + ", target=" + targetUuid
            + ", duration=" + (isPermanent() ? "PERMANENT" : duration + "ms")
            + ", silent=" + silent
            + '}';
    }
}
