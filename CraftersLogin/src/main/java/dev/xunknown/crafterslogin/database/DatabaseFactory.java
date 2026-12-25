package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.gate.LoginGate;
import dev.xunknown.crafterslogin.gate.RustAuthRepository;

/**
 * Factory creating the CraftersGate Rust-backed {@link DatabaseManager}.
 */
public final class DatabaseFactory {

    private DatabaseFactory() {}

    public static RustAuthRepository createDatabase(CraftersLogin plugin, LoginGate gate) {
        String rawType = plugin.getConfig().getString("database.type", "SQLITE").trim().toUpperCase();
        String label = ("MYSQL".equals(rawType) || "MARIADB".equals(rawType)) ? "MySQL (Rust)" : "SQLite (Rust)";
        plugin.getLogger().info("[Database] Initializing " + label + " via CraftersGate native core...");
        return new RustAuthRepository(gate, plugin.getConfig(), plugin.getDataFolder().toPath());
    }

    public static boolean isMySQL(CraftersLogin plugin) {
        String type = plugin.getConfig().getString("database.type", "SQLITE").trim();
        return "mysql".equalsIgnoreCase(type) || "mariadb".equalsIgnoreCase(type);
    }

    public static boolean isSqlite(CraftersLogin plugin) {
        return !isMySQL(plugin);
    }
}
