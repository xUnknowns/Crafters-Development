package dev.xunknown.crafterslogin.velocity;

import org.slf4j.Logger;

import java.nio.file.Path;
import java.util.Map;

/**
 * Factory for creating Velocity database instances based on configuration.
 * Supports H2 (local) and MySQL (external/shared) databases.
 */
public class VelocityDatabaseFactory {

    /**
     * Creates and returns the appropriate VelocityDatabase based on config.
     * 
     * @param rootConfig The root configuration map
     * @param dataDirectory The plugin data directory (for H2)
     * @param logger The logger instance
     * @return VelocityDatabase instance (H2 or MySQL)
     * @throws Exception if database type is invalid or connection fails
     */
    @SuppressWarnings("unchecked")
    public static VelocityDatabase createDatabase(Map<String, Object> rootConfig, Path dataDirectory, Logger logger) throws Exception {
        Map<String, Object> dbConfig = (Map<String, Object>) rootConfig.get("database");
        String type = "h2";
        if (dbConfig != null && dbConfig.get("type") != null) {
            type = dbConfig.get("type").toString().toLowerCase().trim();
        }

        switch (type) {
            case "mysql":
                logger.info("[Database] Using MySQL (shared mode for proxy cluster)");
                return new MySQLDatabase(rootConfig, logger);
            case "h2":
            default:
                logger.info("[Database] Using H2 (local mode)");
                return new H2Database(dataDirectory, logger);
        }
    }
    
    /**
     * Checks if the configured database type is MySQL (shared mode)
     * 
     * @param rootConfig The root configuration map
     * @return true if using MySQL, false if using H2
     */
    @SuppressWarnings("unchecked")
    public static boolean isMySQL(Map<String, Object> rootConfig) {
        Map<String, Object> dbConfig = (Map<String, Object>) rootConfig.get("database");
        if (dbConfig == null || dbConfig.get("type") == null) {
            return false;
        }
        return "mysql".equalsIgnoreCase(dbConfig.get("type").toString());
    }
    
    /**
     * Checks if the configured database type is H2 (local mode)
     * 
     * @param rootConfig The root configuration map
     * @return true if using H2, false if using MySQL
     */
    public static boolean isH2(Map<String, Object> rootConfig) {
        return !isMySQL(rootConfig);
    }
}
