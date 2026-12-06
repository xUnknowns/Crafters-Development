package dev.xunknown.craftersban.gate;

import com.craftersgate.api.wire.GateDecision;
import com.google.inject.Inject;
import dev.xunknown.craftersban.managers.LockdownManager;

/**
 * Delegates lockdown and mutechat state transitions to Rust ({@code BanState} in
 * {@code gate-protocol::ban}) while keeping legacy {@link LockdownManager} getters synchronized.
 */
public final class RustLockdownManager extends LockdownManager {

    private final BanGate gate;

    @Inject
    public RustLockdownManager(BanGate gate) {
        this.gate = gate;
    }

    @Override
    public void setChatMuted(boolean chatMuted) {
        super.setChatMuted(chatMuted);
        if (gate != null) {
            gate.send(BanEnvelopes.setMutechat(chatMuted, ""));
        }
    }

    @Override
    public void setGlobalLockdown(boolean lockdown) {
        super.setGlobalLockdown(lockdown);
        if (gate != null) {
            gate.send(BanEnvelopes.setLockdown(
                    true, lockdown, "global", getLockdownReason("global"), getLockdownStaff("global")));
        }
    }

    @Override
    public void lockServer(String server) {
        super.lockServer(server);
        if (gate != null) {
            gate.send(BanEnvelopes.setLockdown(
                    false, true, server, getLockdownReason(server), getLockdownStaff(server)));
        }
    }

    @Override
    public void unlockServer(String server) {
        super.unlockServer(server);
        if (gate != null) {
            gate.send(BanEnvelopes.setLockdown(false, false, server, "", ""));
        }
    }

    @Override
    public void setLockdownReason(String server, String reason) {
        super.setLockdownReason(server, reason);
        syncServerLockState(server);
    }

    @Override
    public void setLockdownStaff(String server, String staffName) {
        super.setLockdownStaff(server, staffName);
        syncServerLockState(server);
    }

    /** Evaluates login against Rust {@code BanState} (lockdown + bypass bit). */
    public boolean canLogin(String ip, String serverName, boolean hasBypass) {
        if (gate == null) {
            return true;
        }
        GateDecision decision = gate.send(BanEnvelopes.checkLogin(
                BanEnvelopes.ZERO_UUID, ip, serverName, System.currentTimeMillis(), hasBypass));
        return decision.allowed();
    }

    /** Evaluates chat against Rust {@code BanState} (mutechat + shadowban + bypass bits). */
    public boolean canChat(java.util.UUID uuid, String message, boolean muteBypass, boolean shadowImmune) {
        if (gate == null) {
            return true;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.checkChat(uuid, message, muteBypass, shadowImmune));
        return decision.allowed();
    }

    private void syncServerLockState(String server) {
        if (gate == null || server == null) {
            return;
        }
        boolean global = "global".equals(server) && isGlobalLockdown();
        if (global || isServerLocked(server)) {
            gate.send(BanEnvelopes.setLockdown(
                    global, true, server, getLockdownReason(server), getLockdownStaff(server)));
        }
    }
}
