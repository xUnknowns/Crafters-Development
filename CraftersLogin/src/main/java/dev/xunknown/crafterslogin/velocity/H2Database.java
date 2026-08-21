package dev.xunknown.crafterslogin.velocity;

import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.nio.file.Path;

/**
 * H2 Database implementation for Velocity (local storage)
 * Receives premium data from Spigot backend via plugin messaging
 */
public class H2Database implements VelocityDatabase {
    private Connection connection;
    private final Logger logger;
    private final Path dataDirectory;

    public H2Database(Path dataDirectory, Logger logger) throws Exception {
        this.dataDirectory = dataDirectory;
        this.logger = logger;
        
        // Ensure directory exists
        dataDirectory.toFile().mkdirs();
        
        // Register the shaded H2 driver
        try {
            Class.forName("dev.xunknown.crafterslogin.libs.h2.Driver");
        } catch (ClassNotFoundException e) {
            logger.error("H2 Driver not found - shaded class missing", e);
            throw new Exception("H2 Driver not found", e);
        }
        
        // Connect to H2 (file-based mode with absolute path)
        String dbPath = dataDirectory.toAbsolutePath().resolve("crafterslogin").toString();
        this.connection = DriverManager.getConnection("jdbc:h2:file:" + dbPath + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        
        // Initialize tables
        createTables();
        
        logger.info("[Database] H2 connected (local storage for proxy)");
    }

    @Override
    public void createTables() throws SQLException {
        try (Statement stmt = connection.createStatement()) {
            // Premium users table - receives data from Spigot backend
            stmt.execute("CREATE TABLE IF NOT EXISTS premium_users (" +
                "username VARCHAR(32) PRIMARY KEY," +
                "mojang_uuid VARCHAR(36)," +
                "enabled BOOLEAN DEFAULT FALSE," +
                "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                ")");
            
            // Create index
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_premium ON premium_users(enabled)");
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        // Reconnect if closed
        if (connection == null || connection.isClosed()) {
            String dbPath = dataDirectory.toAbsolutePath().resolve("crafterslogin").toString();
            connection = DriverManager.getConnection("jdbc:h2:file:" + dbPath + ";MODE=MySQL;DB_CLOSE_DELAY=-1");
        }
        return connection;
    }

    @Override
    public boolean isConnected() {
        try {
            return connection != null && !connection.isClosed();
        } catch (SQLException e) {
            return false;
        }
    }

    @Override
    public void close() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException e) {
            logger.error("Error closing database: " + e.getMessage());
        }
    }
}
