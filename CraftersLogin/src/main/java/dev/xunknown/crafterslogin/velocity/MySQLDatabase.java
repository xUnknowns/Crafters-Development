package dev.xunknown.crafterslogin.velocity;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

/**
 * MySQL Database implementation for Velocity (shared storage)
 * Used for synchronizing premium data across multiple proxy instances
 */
public class MySQLDatabase implements VelocityDatabase {
    private HikariDataSource dataSource;
    private final Map<String, Object> config;

    @SuppressWarnings("unchecked")
    public MySQLDatabase(Map<String, Object> rootConfig, Logger logger) throws Exception {
        this.config = (Map<String, Object>) rootConfig.get("database");
        
        initializePool();
        createTables();
        
        logger.info("[Database] MySQL connected (shared storage for proxy cluster)");
    }
    
    @SuppressWarnings("unchecked")
    private void initializePool() throws Exception {
        Map<String, Object> mysqlConfig = (Map<String, Object>) config.get("mysql");
        if (mysqlConfig == null) {
            throw new IllegalArgumentException("MySQL configuration not found in proxy-config.yml");
        }
        
        String host = getString(mysqlConfig, "host", "localhost");
        int port = getInt(mysqlConfig, "port", 3306);
        String database = getString(mysqlConfig, "name", "crafterslogin");
        String username = getString(mysqlConfig, "username", "root");
        String password = getString(mysqlConfig, "password", "");
        
        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database + "?useSSL=false&serverTimezone=UTC");
        hikariConfig.setUsername(username);
        hikariConfig.setPassword(password);
        hikariConfig.setDriverClassName("com.mysql.cj.jdbc.Driver");
        
        // Pool settings
        Map<String, Object> poolConfig = (Map<String, Object>) mysqlConfig.get("pool");
        if (poolConfig != null) {
            hikariConfig.setMaximumPoolSize(getInt(poolConfig, "maximum-pool-size", 10));
            hikariConfig.setMinimumIdle(getInt(poolConfig, "minimum-idle", 5));
            hikariConfig.setMaxLifetime(getInt(poolConfig, "maximum-lifetime", 1800000));
            hikariConfig.setConnectionTimeout(getInt(poolConfig, "connection-timeout", 5000));
        } else {
            hikariConfig.setMaximumPoolSize(10);
            hikariConfig.setMinimumIdle(5);
            hikariConfig.setMaxLifetime(1800000);
            hikariConfig.setConnectionTimeout(5000);
        }
        
        // Additional settings
        hikariConfig.addDataSourceProperty("cachePrepStmts", "true");
        hikariConfig.addDataSourceProperty("prepStmtCacheSize", "250");
        hikariConfig.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        
        this.dataSource = new HikariDataSource(hikariConfig);
    }
    
    private String getString(Map<String, Object> map, String key, String defaultValue) {
        Object value = map.get(key);
        return value != null ? value.toString() : defaultValue;
    }
    
    private int getInt(Map<String, Object> map, String key, int defaultValue) {
        Object value = map.get(key);
        if (value instanceof Number) {
            return ((Number) value).intValue();
        }
        return value != null ? Integer.parseInt(value.toString()) : defaultValue;
    }

    @Override
    public void createTables() throws SQLException {
        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            
            // Premium users table
            stmt.execute("CREATE TABLE IF NOT EXISTS premium_users (" +
                "username VARCHAR(32) PRIMARY KEY," +
                "mojang_uuid VARCHAR(36)," +
                "enabled BOOLEAN DEFAULT FALSE," +
                "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
            
            // Create index
            stmt.execute("CREATE INDEX IF NOT EXISTS idx_premium ON premium_users(enabled)");
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        return dataSource.getConnection();
    }

    @Override
    public boolean isConnected() {
        try (Connection conn = dataSource.getConnection()) {
            return conn.isValid(5);
        } catch (SQLException e) {
            return false;
        }
    }

    @Override
    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
