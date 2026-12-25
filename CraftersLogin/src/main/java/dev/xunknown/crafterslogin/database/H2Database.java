package dev.xunknown.crafterslogin.database;

/**
 * Deprecated marker class. Local storage is now handled by CraftersGate Rust SQLite.
 *
 * @deprecated Replaced by {@link dev.xunknown.crafterslogin.gate.RustAuthRepository}.
 */
@Deprecated(forRemoval = true)
public final class H2Database {
    private H2Database() {}
}
