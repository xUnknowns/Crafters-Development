package com.craftersgate.api.wire;

/**
 * Constants of the binary contract shared with the Rust core.
 *
 * <p>This type is the Java half of {@code gate_protocol::wire}. Every constant here has a
 * counterpart in <code>gate-core-rust/crates/gate-protocol/src/wire.rs</code> or
 * <code>engine.rs</code>, and the two must move together: bumping {@link #VERSION} without
 * rebuilding the core is detected at runtime, not silently ignored.</p>
 *
 * <p>Adding an event or effect kind is <em>not</em> a layout change: {@link GateEnvelope#kind()}
 * and {@link GateEffect#kind()} are open 16-bit values, so a satellite can adopt a new event
 * without waiting for a core release. Unknown kinds are passed through untouched instead of
 * being rejected.</p>
 */
public final class GateWire {

    /** Layout version. Must equal {@code gate_protocol::wire::WIRE_VERSION}. */
    public static final int VERSION = 1;

    static final byte[] MAGIC_ENVELOPE = {'C', 'G', 'A', 'E'};
    static final byte[] MAGIC_DECISION = {'C', 'G', 'A', 'D'};

    /** Whole-message ceiling, checked before decoding so a malicious payload cannot allocate. */
    public static final int MAX_MESSAGE_BYTES = 64 * 1024;

    /** Argument ceiling for one envelope or one effect. */
    public static final int MAX_ARGS = 64;

    /** Effect ceiling for one decision. */
    public static final int MAX_EFFECTS = 64;

    /** Byte ceiling for a single text argument. */
    public static final int MAX_TEXT_BYTES = 4096;

    private GateWire() {
        throw new AssertionError("No instances.");
    }

    /** Type tag of a {@link GateArg}. Mirrors {@code gate_protocol::wire::tag}. */
    public static final class ArgTag {
        public static final int LONG = 1;
        public static final int DECIMAL = 2;
        public static final int POSITION = 3;
        public static final int TEXT = 4;

        private ArgTag() {
            throw new AssertionError("No instances.");
        }
    }

    /** Event kinds the core understands. Mirrors {@code gate_protocol::engine::event}. */
    public static final class EventKind {
        public static final int HEARTBEAT = 0;
        public static final int PLAYER_MOVE = 1;
        public static final int BLOCK_BREAK = 2;
        public static final int CHAT = 3;

        private EventKind() {
            throw new AssertionError("No instances.");
        }
    }

    /**
     * Conditions the satellite pre-resolves into {@link GateEnvelope#flags()}.
     *
     * <p>This is the reason the core never needs to query the server: permissions, bypasses and
     * exemptions are already reduced to bits before the envelope is built. Mirrors
     * {@code gate_protocol::engine::flags}.</p>
     */
    public static final class Flags {
        /** The subject must not move. */
        public static final int MOVEMENT_LOCKED = 1;
        /** The subject must not modify the world. */
        public static final int INTERACTION_LOCKED = 1 << 1;
        /** The subject must not speak in public channels. */
        public static final int CHAT_LOCKED = 1 << 2;

        private Flags() {
            throw new AssertionError("No instances.");
        }
    }

    /** Effect kinds the plugin knows how to apply. Mirrors {@code gate_protocol::engine::effect}. */
    public static final class EffectKind {
        /** {@code args: Text(key)} - message key resolved by the satellite, never by the core. */
        public static final int NOTICE = 1;

        private EffectKind() {
            throw new AssertionError("No instances.");
        }
    }

    /**
     * Event kinds owned by the CraftersStaff domain, mirrored from {@code gate_protocol::staff}.
     *
     * <p>The range starts at {@code 0x0100} so it never overlaps {@link EventKind}, and both
     * domains share one envelope: the base engine answers kinds below the range, the Staff pass
     * answers the rest.</p>
     */
    public static final class StaffEvent {
        /** {@code Int(enabled), Int(silent), Text(name)} */
        public static final int SET_VANISH = 0x0100;
        /** {@code Int(silent), Text(name)} */
        public static final int TOGGLE_VANISH = 0x0101;
        /** {@code Int(enabled), Text(staffUuid), Text(staffName), Text(targetName)} */
        public static final int SET_FREEZE = 0x0102;
        /** {@code Int(enabled), Text(name)} */
        public static final int SET_STAFF_CHAT = 0x0103;
        /** {@code Text(name)} */
        public static final int TOGGLE_STAFF_CHAT = 0x0104;
        /** {@code Text(message), Text(name)} */
        public static final int STAFF_CHAT_MESSAGE = 0x0105;
        /** {@code Text(targetUuid), Text(targetName), Text(message), Text(name)} */
        public static final int FREEZE_CHAT = 0x0106;
        /** No arguments: drops the subject's binding to a frozen player. */
        public static final int CLEAR_CHAT_TARGET = 0x0107;

        public static final int PLAYER_JOIN = 0x0110;
        public static final int PLAYER_QUIT = 0x0111;
        public static final int MOVE = 0x0112;
        public static final int INTERACT = 0x0113;
        public static final int BLOCK_BREAK = 0x0114;
        public static final int BLOCK_PLACE = 0x0115;
        public static final int DAMAGE_TAKEN = 0x0116;
        /** {@code Text(name)} */
        public static final int DAMAGE_DEALT = 0x0117;
        /** {@code Text(command)} */
        public static final int COMMAND = 0x0118;
        /** {@code Text(message), Text(name)} */
        public static final int CHAT = 0x0119;
        public static final int PICKUP = 0x011a;
        public static final int MOB_TARGET = 0x011b;
        /** {@code Int(vanished), Text(name)} - rehydrates persisted state on login. */
        public static final int RESTORE = 0x011c;

        /** {@code Int(invisibleToMobs), Int(banOnQuit), Text(banCommand)} */
        public static final int CONFIG = 0x0130;

        // Staff mode, mirrored from {@code gate_protocol::staff_mode::event}. Kept in their own
        // sub-range so the router can hand them over with one comparison.

        /** {@code Int(enabled), Int(silent), Int(nowMillis), Text(name)} */
        public static final int MODE_SET = 0x0140;
        /** {@code Int(enabled), Int(nowMillis), Text(name)} - records state, no inventory work. */
        public static final int MODE_ADOPT = 0x0141;
        /** {@code Int(silent), Text(name)} */
        public static final int MODE_RESTORE = 0x0142;
        /** {@code Int x11, Text(whitelistCsv), Text(id:slot)...} */
        public static final int MODE_CONFIG = 0x0143;
        /** {@code Text(command)} */
        public static final int MODE_COMMAND = 0x0144;
        /** No arguments: block break and block place. */
        public static final int MODE_BUILD = 0x0145;
        /** {@code Int(container)} */
        public static final int MODE_INTERACT = 0x0146;
        /** {@code Int(dealt)} */
        public static final int MODE_DAMAGE = 0x0147;
        /** {@code Text(itemId)} - empty when the stack is not a staff item. */
        public static final int MODE_DROP = 0x0148;
        /** {@code Int(currentIsStaff), Int(cursorIsStaff), Int(holderIsSelf), Int(holderInStaffMode)} */
        public static final int MODE_INVENTORY = 0x0149;
        /** No arguments: pressure plates and the rest of the physical triggers. */
        public static final int MODE_PHYSICAL = 0x014a;
        /** {@code Text(name)} */
        public static final int MODE_QUIT = 0x014b;
        /** No arguments: an item is about to be picked up by the subject. */
        public static final int MODE_PICKUP = 0x014c;

        /** {@code Int(nowMillis), Text(material), Text(name)} - one watched block was broken. */
        public static final int ALERT_MINING = 0x0150;
        /** {@code Int(nowMillis), Int(tpsHundredths)} */
        public static final int ALERT_TPS = 0x0151;
        /**
         * {@code Int x9, Text(miningPermission), Text(tpsPermission), Text(watched)...} - the nine
         * switches are, in order: miningEnabled, miningThreshold, miningIntervalMs,
         * miningAlertStaff, miningProxy, tpsEnabled, tpsThresholdHundredths, tpsIntervalMs,
         * tpsAlertStaff.
         */
        public static final int ALERT_CONFIG = 0x0152;

        private StaffEvent() {
            throw new AssertionError("No instances.");
        }
    }

    /** Effect kinds owned by the CraftersStaff domain, mirrored from {@code gate_protocol::staff}. */
    public static final class StaffEffect {
        /** {@code Text(key), Text(target), Text(staff), Text(body)} */
        public static final int MESSAGE = 0x0100;
        /** Same payload, addressed to {@code args[0]} as a UUID instead of the subject. */
        public static final int MESSAGE_TO = 0x0101;
        public static final int VANISH_HIDE = 0x0102;
        public static final int VANISH_SHOW = 0x0103;
        public static final int VANISH_SYNC_ON_JOIN = 0x0104;
        /** {@code Text(staffName)} */
        public static final int FREEZE_LOCK = 0x0110;
        /** {@code Text(staffName)} */
        public static final int FREEZE_UNLOCK = 0x0111;
        /** {@code Text(speaker), Text(message), Text(other), Text(mode)} */
        public static final int FREEZE_CHAT_ROUTE = 0x0112;
        /** {@code Text(message), Text(name)} */
        public static final int STAFF_CHAT_BROADCAST = 0x0113;
        /** {@code Int(domain), Int(value), Text(uuid), Text(detail)} */
        public static final int STATE = 0x0114;
        /** {@code Text(command)} */
        public static final int RUN_CONSOLE_COMMAND = 0x0115;
        /** No arguments: snapshot the real inventory, armour and experience. */
        public static final int MODE_SNAPSHOT = 0x0120;
        /** No arguments: restore and discard a snapshot left by an unfinished session. */
        public static final int MODE_RECOVER = 0x0121;
        /** {@code Int(gamemode), Int(flight), Int(nightVision), Text(name), Text(id:slot)...} */
        public static final int MODE_ENTER = 0x0122;
        /** {@code Text(name)} */
        public static final int MODE_EXIT = 0x0123;
        /**
         * {@code Text(kind), Text(audience), Text(permission), Text(key), Text(name), Text(k), Text(v)...}
         *
         * <p>{@code kind} is {@code mining} or {@code tps}; {@code audience} is {@code staff},
         * {@code all} or {@code webhook}. The satellite resolves the key and ships the webhook.
         */
        public static final int ALERT = 0x0130;

        private StaffEffect() {
            throw new AssertionError("No instances.");
        }
    }

    /**
     * Conditions the satellite pre-resolves for the Staff domain.
     *
     * <p>Bits start at 8 so they can share a word with {@link Flags}. A collision would silently
     * freeze a vanished player, so the offset is part of the contract.</p>
     */
    public static final class StaffFlags {
        /** The subject may see vanished players. */
        public static final int VANISH_VIEW = 1 << 8;
        /** The subject hides even from holders of {@link #VANISH_VIEW}. */
        public static final int VANISH_TOTAL = 1 << 9;
        /** The subject cannot be frozen. */
        public static final int FREEZE_BYPASS = 1 << 10;
        /** The subject keeps its commands even when the staff-mode whitelist would block them. */
        public static final int MODE_WHITELIST_BYPASS = 1 << 11;
        /** The subject must not be counted by the alert rules (staff bypass or creative mode). */
        public static final int ALERT_BYPASS = 1 << 12;

        private StaffFlags() {
            throw new AssertionError("No instances.");
        }
    }

    /**
     * Event kinds owned by the records domain, mirrored from {@code gate_protocol::records::event}.
     *
     * <p>These are answered by {@code gate-store}, not by the in-memory staff pass, and their
     * effects are <em>data</em> rather than side actions: a satellite consumes them with
     * {@code exchange} instead of {@code dispatch}, so they never reach the actuator.</p>
     */
    public static final class RecordsEvent {
        /** {@code Int(backend), Text(host), Int(port), Text(database), Text(user), Text(password), Int(useSsl), Text(sqlitePath)} */
        public static final int STORE_CONFIG = 0x0160;
        /** {@code Int(now), Text(reporter), Text(reported), Text(category), Text(explanation)} */
        public static final int REPORT_SUBMIT = 0x0161;
        /** {@code Int(page), Int(status), Text(query)} - status {@code -1} means every status. */
        public static final int REPORT_LIST = 0x0162;
        /** {@code Text(id)} */
        public static final int REPORT_GET = 0x0163;
        /** {@code Text(id)} */
        public static final int REPORT_REMOVE = 0x0164;
        /** {@code Int(now), Text(id), Text(staff)} */
        public static final int REPORT_CLAIM = 0x0165;
        /** {@code Int(now), Text(target), Text(staff), Text(content)} */
        public static final int NOTE_SUBMIT = 0x0166;
        /** {@code Int(page), Int(status), Text(query)} */
        public static final int NOTE_LIST = 0x0167;
        /** {@code Text(id)} */
        public static final int NOTE_GET = 0x0168;
        /** {@code Text(id), Text(actor), Int(admin)} */
        public static final int NOTE_REMOVE = 0x0169;
        /** {@code Int(now), Text(id), Int(status), Text(actor), Int(admin)} */
        public static final int NOTE_STATUS = 0x016a;
        /** {@code Int(now), Text(id), Text(actor), Int(admin)} */
        public static final int NOTE_COMPLETE = 0x016b;
        /** {@code Text(target), Int(page)} - completed notes of one player, ten per page. */
        public static final int NOTE_HISTORY = 0x016c;
        /** One-time YAML migration; nine arguments, see {@code records.rs}. */
        public static final int REPORT_IMPORT = 0x016d;
        /** One-time YAML migration; eight arguments, see {@code records.rs}. */
        public static final int NOTE_IMPORT = 0x016e;
        /** {@code Int(now), Text(uuid), Text(name), Text(action), Text(details)} */
        public static final int LOG_ACTION = 0x016f;
        /** {@code Text(uuid)} */
        public static final int STATE_LOAD = 0x0170;
        /** {@code Text(uuid), Int(staff), Int(vanish), Int(freeze), Text(server)} */
        public static final int STATE_SAVE = 0x0171;
        /** {@code Int(cutoff)} - drops log lines older than the cutoff. */
        public static final int LOGS_PURGE = 0x0172;
        /** {@code Int(limit), Int(offset)} */
        public static final int LOGS_LIST = 0x0173;
        /** No arguments: reports whether the pool is ready and which backend it is. */
        public static final int STORE_HEALTH = 0x0174;
        public static final int NOTE_ASSIGN = 0x0175;

        private RecordsEvent() {
            throw new AssertionError("No instances.");
        }
    }

    /**
     * Effect kinds owned by the records domain, mirrored from
     * {@code gate_protocol::records::effect}.
     *
     * <p>They share the numeric window with {@link StaffEvent} on purpose: events and effects are
     * decoded from different messages, so the ranges never collide at runtime.</p>
     */
    public static final class RecordsEffect {
        /** {@code Int(kind), Int(page), Int(totalPages), Int(totalItems), Int(pageSize)} */
        public static final int RECORDS_PAGE = 0x0140;
        /** Ten arguments, see {@code records.rs}: {@code kind, id, numeric, primary, secondary, tertiary, body, created, status, staff}. */
        public static final int RECORD_ENTRY = 0x0141;
        /** Twelve arguments: {@code kind, found, id, numeric, created, status, completed, f0..f4}. */
        public static final int RECORD_INFO = 0x0142;
        /** {@code Text(key), Text(id), Int(numeric)} - a status change may append one extra int. */
        public static final int ACK = 0x0143;
        /** {@code Text(code), Text(detail)} - the record was rejected; the satellite maps the code. */
        public static final int FAILURE = 0x0144;
        /** {@code Int(found), Int(staff), Int(vanish), Int(freeze), Text(server)} */
        public static final int PLAYER_STATE = 0x0145;
        /** {@code Int(id), Text(uuid), Text(name), Text(action), Text(details), Int(created)} */
        public static final int LOG_ENTRY = 0x0146;
        /** {@code Int(ready), Int(backend), Text(detail)} */
        public static final int HEALTH = 0x0147;

        private RecordsEffect() {
            throw new AssertionError("No instances.");
        }
    }

    /** Which family a page or a record row belongs to. Mirrors {@code records::Kind}. */
    public static final class RecordKind {
        public static final int REPORT = 1;
        public static final int NOTE = 2;

        private RecordKind() {
            throw new AssertionError("No instances.");
        }
    }

    /** Which engine opened the pool. Mirrors {@code gate_store::Backend}. */
    public static final class RecordsBackend {
        public static final int MYSQL = 1;
        public static final int SQLITE = 2;

        private RecordsBackend() {
            throw new AssertionError("No instances.");
        }
    }

    /** Domains carried by {@link StaffEffect#STATE}. Mirrors {@code gate_protocol::staff::domain}. */
    public static final class StateDomain {
        public static final int VANISH = 1;
        public static final int FROZEN = 2;
        public static final int STAFF_CHAT = 3;
        /** The subject is a staff member chatting with a frozen player, named in the detail. */
        public static final int CHAT_TARGET = 4;
        /** The subject is on duty. Mirrors {@code gate_protocol::staff::domain::STAFF_MODE}. */
        public static final int STAFF_MODE = 5;

        private StateDomain() {
            throw new AssertionError("No instances.");
        }
    }
}
