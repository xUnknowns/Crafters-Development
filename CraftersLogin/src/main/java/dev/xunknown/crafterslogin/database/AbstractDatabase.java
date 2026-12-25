package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;

/**
 * Deprecated placeholder kept only for source compatibility.
 * Database persistence now executes natively inside CraftersGate Rust core.
 *
 * @deprecated Replaced by {@link dev.xunknown.crafterslogin.gate.RustAuthRepository}.
 */
@Deprecated(forRemoval = true)
public abstract class AbstractDatabase implements DatabaseManager {
    protected final CraftersLogin plugin;

    protected AbstractDatabase(CraftersLogin plugin) {
        this.plugin = plugin;
    }
}
