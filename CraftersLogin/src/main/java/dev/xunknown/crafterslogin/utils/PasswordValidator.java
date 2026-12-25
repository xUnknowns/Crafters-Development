package dev.xunknown.crafterslogin.utils;

import com.craftersgate.api.wire.GateDecision;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.gate.LoginEnvelopes;
import dev.xunknown.crafterslogin.gate.LoginGate;
import org.bukkit.entity.Player;

/**
 * Evaluates password complexity requirements inside CraftersGate's native Rust core.
 */
public class PasswordValidator {

    private final CraftersLogin plugin;

    public PasswordValidator(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    /**
     * Returns the locale key describing the violation, or {@code null} when valid.
     */
    public String validatePassword(Player player, String password) {
        boolean enabled = plugin.getConfig().getBoolean("security.password-complexity.enabled", true);
        if (!enabled) {
            return null;
        }

        int minLen = plugin.getConfig().getInt("security.password-complexity.min-length", 8);
        boolean requireNum = plugin.getConfig().getBoolean("security.password-complexity.require-number", true);
        boolean requireSpecial = plugin.getConfig().getBoolean("security.password-complexity.require-special-char", true);
        boolean preventUsername = plugin.getConfig().getBoolean("security.password-complexity.prevent-username-as-password", true);

        LoginGate gate = plugin.getLoginGate();
        if (gate == null) {
            return "errors.generic";
        }

        GateDecision decision = gate.send(LoginEnvelopes.passwordValidate(
                player.getName(),
                password,
                true,
                minLen,
                requireNum,
                requireSpecial,
                preventUsername));
        return decision.allowed() ? null : decision.reason();
    }
}
