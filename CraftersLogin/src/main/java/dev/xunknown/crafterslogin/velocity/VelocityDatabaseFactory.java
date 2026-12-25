package dev.xunknown.crafterslogin.velocity;

import java.nio.file.Path;
import java.util.Map;

/**
 * Creates a Rust-backed {@link VelocityDatabase} bound to {@link ProxyRustLoginBridge}.
 */
public final class VelocityDatabaseFactory {

    private VelocityDatabaseFactory() {}

    public static VelocityDatabase createDatabase(
            ProxyRustLoginBridge bridge, Map<String, Object> rootConfig, Path dataDirectory) {
        boolean ready = bridge != null && bridge.configureStore(rootConfig, dataDirectory);
        return new VelocityDatabase() {
            @Override
            public boolean isConnected() {
                return ready && bridge.isAvailable();
            }

            @Override
            public ProxyRustLoginBridge getBridge() {
                return bridge;
            }
        };
    }

    @SuppressWarnings("unchecked")
    public static boolean isMySQL(Map<String, Object> rootConfig) {
        if (rootConfig == null) return false;
        Object rawDb = rootConfig.get("database");
        if (!(rawDb instanceof Map<?, ?> dbConfig)) return false;
        Object type = dbConfig.get("type");
        if (type == null) return false;
        String t = type.toString().trim();
        return "mysql".equalsIgnoreCase(t) || "mariadb".equalsIgnoreCase(t);
    }
}
