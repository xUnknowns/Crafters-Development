package dev.xunknown.crafterslogin.managers;

import com.craftersgate.api.wire.GateDecision;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.gate.LoginEnvelopes;
import dev.xunknown.crafterslogin.gate.LoginGate;

/**
 * BruteForceManager — Delegates per-IP failed login tracking and temporary/permanent lockouts
 * to CraftersGate's native Rust core.
 */
public class BruteForceManager {

    private final CraftersLogin plugin;

    public BruteForceManager(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public String checkIp(String ip) {
        if (!plugin.getConfig().getBoolean("security.brute-force.enabled", true) || ip == null || ip.isBlank()) {
            return null;
        }

        LoginGate gate = plugin.getLoginGate();
        if (gate == null) return null;

        GateDecision decision = gate.send(LoginEnvelopes.bruteForceCheck(ip, System.currentTimeMillis()));
        LoginEnvelopes.BruteForceStatus status = LoginEnvelopes.extractBruteForceStatus(decision);
        if (!status.blocked()) {
            return null;
        }
        return status.permanent() ? "security.brute-force-perm-ban" : "security.brute-force-temp-ban";
    }

    public boolean hasFailedAttempts(String ip) {
        if (ip == null || ip.isBlank()) return false;
        LoginGate gate = plugin.getLoginGate();
        if (gate == null) return false;

        GateDecision decision = gate.send(LoginEnvelopes.bruteForceCheck(ip, System.currentTimeMillis()));
        return LoginEnvelopes.extractBruteForceStatus(decision).failedAttempts() > 0;
    }

    public void recordFailedAttempt(String ip) {
        if (!plugin.getConfig().getBoolean("security.brute-force.enabled", true) || ip == null || ip.isBlank()) {
            return;
        }
        LoginGate gate = plugin.getLoginGate();
        if (gate == null) return;

        int maxBeforeWarn = plugin.getConfig().getInt("security.brute-force.max-attempts-before-warning", 3);
        int tempBanMins = plugin.getConfig().getInt("security.brute-force.minutes-ban-after-5-fails", 5);
        boolean permBan = plugin.getConfig().getBoolean("security.brute-force.perm-ban-after-10-fails", true);

        GateDecision decision = gate.send(LoginEnvelopes.bruteForceFail(
                ip, System.currentTimeMillis(), maxBeforeWarn, tempBanMins, permBan));
        LoginEnvelopes.BruteForceStatus status = LoginEnvelopes.extractBruteForceStatus(decision);

        if (status.permanent()) {
            plugin.getLogger().warning("[Security] Blocked repeat brute-force attempts (" + status.failedAttempts() + " failures, permanent lock).");
        } else if (status.blocked()) {
            plugin.getLogger().warning("[Security] Temporary login lock applied for " + tempBanMins + " mins (" + status.failedAttempts() + " failures).");
        } else if (status.failedAttempts() >= maxBeforeWarn) {
            plugin.getLogger().info("[Security] Brute-force warning threshold reached (" + status.failedAttempts() + " failed attempts).");
        }
    }

    public void recordSuccessfulLogin(String ip) {
        if (ip == null || ip.isBlank()) return;
        LoginGate gate = plugin.getLoginGate();
        if (gate != null) {
            gate.send(LoginEnvelopes.bruteForceSuccess(ip));
        }
    }

    public long getRemainingMinutes(String ip) {
        if (ip == null || ip.isBlank()) return 0;
        LoginGate gate = plugin.getLoginGate();
        if (gate == null) return 0;

        GateDecision decision = gate.send(LoginEnvelopes.bruteForceCheck(ip, System.currentTimeMillis()));
        LoginEnvelopes.BruteForceStatus status = LoginEnvelopes.extractBruteForceStatus(decision);
        return status.blocked() ? status.remainingMinutes() : 0;
    }
}
