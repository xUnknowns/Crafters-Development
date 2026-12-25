package dev.xunknown.crafterslogin.database;

/**
 * Deprecated marker class. MySQL storage is now handled natively by CraftersGate Rust core.
 *
 * @deprecated Replaced by {@link dev.xunknown.crafterslogin.gate.RustAuthRepository}.
 */
@Deprecated(forRemoval = true)
public final class MySQLDatabase {
    private MySQLDatabase() {}
}
