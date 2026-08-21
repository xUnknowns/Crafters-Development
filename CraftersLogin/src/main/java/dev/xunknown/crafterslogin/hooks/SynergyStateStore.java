package dev.xunknown.crafterslogin.hooks;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Map;

/**
 * SynergyStateStore — Stores the pre-authentication CraftersStaff state for each player.
 *
 * When a player joins and is not yet authenticated, CraftersLogin queries CraftersStaff
 * for StaffMode and Vanish states, temporarily disables them, and stores the results here.
 * After authentication succeeds, the stored state is restored.
 */
public class SynergyStateStore {

    public static final class StaffState {
        public final boolean wasStaffMode;
        public final boolean wasVanished;

        public StaffState(boolean wasStaffMode, boolean wasVanished) {
            this.wasStaffMode = wasStaffMode;
            this.wasVanished = wasVanished;
        }

        public boolean needsRestore() {
            return wasStaffMode || wasVanished;
        }
    }

    private final Map<UUID, StaffState> pendingRestore = new ConcurrentHashMap<>();

    public void store(UUID uuid, boolean wasStaffMode, boolean wasVanished) {
        pendingRestore.put(uuid, new StaffState(wasStaffMode, wasVanished));
    }

    public StaffState getAndRemove(UUID uuid) {
        return pendingRestore.remove(uuid);
    }

    public boolean hasPending(UUID uuid) {
        return pendingRestore.containsKey(uuid);
    }

    public void remove(UUID uuid) {
        pendingRestore.remove(uuid);
    }
}
