package com.craftersstaff.plugin.gate;

import com.craftersgate.api.wire.GateWire;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Read-only mirror of the state the Rust core owns.
 *
 * <p>It exists because a handful of call sites must answer synchronously inside the same tick
 * ({@code isVanished} while a menu renders, {@code isFrozen} while a menu item is built). Asking
 * the core for those would mean a JNI round trip per call for a value that changes twice an hour.</p>
 *
 * <p>It is fed <em>only</em> by {@link GateWire.StaffEffect#STATE} effects, which the core emits
 * next to every state change it makes. Nothing here ever writes a decision: if this cache and the
 * core ever disagree, the core is right and this is a bug.</p>
 */
public final class StaffLocalState {

    private final Set<UUID> vanished = ConcurrentHashMap.newKeySet();
    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();
    private final Set<UUID> staffChat = ConcurrentHashMap.newKeySet();
    private final Set<UUID> staffMode = ConcurrentHashMap.newKeySet();
    private final Set<UUID> exitingStaffMode = ConcurrentHashMap.newKeySet();
    /** Staff member -> the entry timestamp the core published with the bit. */
    private final Map<UUID, Long> staffModeSince = new ConcurrentHashMap<>();
    /** Frozen player -> the staff member who froze them. */
    private final Map<UUID, UUID> freezers = new ConcurrentHashMap<>();
    /** Staff member -> the frozen player they are talking to. */
    private final Map<UUID, UUID> chatTargets = new ConcurrentHashMap<>();

    public boolean isVanished(UUID subject) {
        return vanished.contains(subject);
    }

    public boolean isFrozen(UUID subject) {
        return frozen.contains(subject);
    }

    public boolean inStaffChat(UUID subject) {
        return staffChat.contains(subject);
    }

    public boolean isInStaffMode(UUID subject) {
        return staffMode.contains(subject);
    }

    public boolean isExitingStaffMode(UUID subject) {
        return exitingStaffMode.contains(subject);
    }

    public void markExitingStaffMode(UUID subject) {
        if (subject != null) {
            exitingStaffMode.add(subject);
        }
    }

    public void clearExitingStaffMode(UUID subject) {
        if (subject != null) {
            exitingStaffMode.remove(subject);
        }
    }

    /**
     * Epoch milliseconds at which the core says the subject went on duty.
     *
     * @return {@code 0} when the subject is not on duty, so callers can render "0s" without a
     *         second lookup
     */
    public long staffModeSince(UUID subject) {
        return staffModeSince.getOrDefault(subject, 0L);
    }

    public UUID freezerOf(UUID subject) {
        return freezers.get(subject);
    }

    public UUID chatTargetOf(UUID staff) {
        return chatTargets.get(staff);
    }

    /** Snapshot, so callers can iterate while effects keep arriving. */
    public Set<UUID> vanished() {
        return Set.copyOf(vanished);
    }

    /** Snapshot, so callers can iterate while effects keep arriving. */
    public Set<UUID> frozen() {
        return Set.copyOf(frozen);
    }

    /** Snapshot of the members on duty. */
    public Set<UUID> inStaffMode() {
        return Set.copyOf(staffMode);
    }

    /**
     * Applies one {@code STATE} effect.
     *
     * @param domain one of {@link GateWire.StateDomain}
     * @param value  non-zero sets the bit, zero clears it
     * @param subject who the bit belongs to
     * @param detail the companion UUID, meaning depends on the domain
     */
    public void apply(int domain, int value, UUID subject, String detail) {
        boolean on = value != 0;
        UUID companion = uuidOrNull(detail);

        if (domain == GateWire.StateDomain.VANISH) {
            if (on) {
                vanished.add(subject);
            } else {
                vanished.remove(subject);
            }
        } else if (domain == GateWire.StateDomain.FROZEN) {
            if (on) {
                frozen.add(subject);
                if (companion != null) {
                    freezers.put(subject, companion);
                }
            } else {
                frozen.remove(subject);
                freezers.remove(subject);
            }
        } else if (domain == GateWire.StateDomain.STAFF_CHAT) {
            if (on) {
                staffChat.add(subject);
            } else {
                staffChat.remove(subject);
            }
        } else if (domain == GateWire.StateDomain.CHAT_TARGET) {
            if (on && companion != null) {
                chatTargets.put(subject, companion);
            } else {
                chatTargets.remove(subject);
            }
        } else if (domain == GateWire.StateDomain.STAFF_MODE) {
            if (on) {
                staffMode.add(subject);
                long since = epoch(detail);
                if (since > 0L) {
                    staffModeSince.put(subject, since);
                }
            } else {
                staffMode.remove(subject);
        exitingStaffMode.remove(subject);
                staffModeSince.remove(subject);
            }
        }
    }

    /** Drops every trace of a player. The core does the same on quit; this is the local half. */
    public void forget(UUID subject) {
        vanished.remove(subject);
        frozen.remove(subject);
        staffChat.remove(subject);
        staffMode.remove(subject);
        exitingStaffMode.remove(subject);
        staffModeSince.remove(subject);
        freezers.remove(subject);
        chatTargets.remove(subject);
        chatTargets.values().removeIf(target -> target.equals(subject));
    }

    /** The detail of a {@code STAFF_MODE} bit is the entry timestamp; anything else means "now". */
    private static long epoch(String value) {
        if (value == null || value.isBlank()) {
            return 0L;
        }
        try {
            return Long.parseLong(value.trim());
        } catch (NumberFormatException malformed) {
            return 0L;
        }
    }

    private static UUID uuidOrNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException malformed) {
            return null;
        }
    }
}
