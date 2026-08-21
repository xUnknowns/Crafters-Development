package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;

/**
 * Factory for creating database instances based on configuration.
 * Supports H2 (local) and MySQL (external/shared) databases.
 */
public class DatabaseFactory {

    /**
     * Creates and returns the appropriate DatabaseManager based on config.
     * 
     * @param plugin The plugin instance
     * @return DatabaseManager instance (H2 or MySQL)
     * @throws Exception if database type is invalid or connection fails
     */
    public static DatabaseManager createDatabase(CraftersLogin plugin) throws Exception {
        String type = plugin.getConfig().getString("database.type", "h2").toLowerCase().trim();

        switch (type) {
            case "mysql":
                plugin.getLogger().info("[Database] Using MySQL (external/shared mode)");
                return new MySQLDatabase(plugin);
            case "h2":
            default:
                plugin.getLogger().info("[Database] Using H2 (local mode)");
                return new H2Database(plugin);
        }
    }
    
    /**
     * Checks if the configured database type is MySQL (shared mode)
     * 
     * @param plugin The plugin instance
     * @return true if using MySQL, false if using H2
     */
    public static boolean isMySQL(CraftersLogin plugin) {
        return "mysql".equalsIgnoreCase(plugin.getConfig().getString("database.type", "h2"));
    }
    
    /**
     * Checks if the configured database type is H2 (local mode)
     * 
     * @param plugin The plugin instance
     * @return true if using H2, false if using MySQL
     */
    public static boolean isH2(CraftersLogin plugin) {
        return !isMySQL(plugin);
    }
}
