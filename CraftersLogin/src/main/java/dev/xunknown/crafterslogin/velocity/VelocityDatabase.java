package dev.xunknown.crafterslogin.velocity;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Interface for Velocity database connections (H2 or MySQL)
 */
public interface VelocityDatabase {
    
    /**
     * Get a database connection
     * @return SQL Connection
     * @throws SQLException if connection fails
     */
    Connection getConnection() throws SQLException;
    
    /**
     * Check if database is connected
     * @return true if connected
     */
    boolean isConnected();
    
    /**
     * Create required tables
     * @throws SQLException if table creation fails
     */
    void createTables() throws SQLException;
    
    /**
     * Close database connection
     */
    void close();
}
