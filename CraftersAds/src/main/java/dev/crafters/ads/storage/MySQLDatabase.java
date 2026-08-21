package dev.crafters.ads.storage;

import com.zaxxer.hikari.HikariConfig;
import dev.crafters.ads.CraftersAds;
import org.bukkit.configuration.ConfigurationSection;

public class MySQLDatabase extends HikariDatabase {

    public MySQLDatabase(CraftersAds plugin) {
        super(plugin);
    }

    @Override
    protected HikariConfig getHikariConfig() {
        HikariConfig config = new HikariConfig();
        ConfigurationSection dbConfig = plugin.getConfig().getConfigurationSection("database.mysql");
        
        String host = dbConfig.getString("host", "localhost");
        int port = dbConfig.getInt("port", 3306);
        String database = dbConfig.getString("database", "craftersads");
        String username = dbConfig.getString("username", "root");
        String password = dbConfig.getString("password", "");

        config.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database + "?useSSL=false&characterEncoding=utf8");
        config.setUsername(username);
        config.setPassword(password);
        
        config.setMaximumPoolSize(dbConfig.getInt("pool.maximum-pool-size", 10));
        config.setMinimumIdle(dbConfig.getInt("pool.minimum-idle", 2));
        config.setMaxLifetime(dbConfig.getLong("pool.max-lifetime", 1800000));
        config.setConnectionTimeout(dbConfig.getLong("pool.connection-timeout", 30000));
        
        config.setPoolName("CraftersAds-MySQL");
        
        // Optimizations for MySQL
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");

        return config;
    }

    @Override
    protected String getCreateAdsTableQuery() {
        return "CREATE TABLE IF NOT EXISTS ads (" +
                "id VARCHAR(36) PRIMARY KEY, " +
                "owner VARCHAR(36) NOT NULL, " +
                "message TEXT NOT NULL, " +
                "tier VARCHAR(64) NOT NULL, " +
                "color VARCHAR(16), " +
                "title VARCHAR(64), " +
                "discord BOOLEAN NOT NULL, " +
                "created_at BIGINT NOT NULL, " +
                "expires_at BIGINT NOT NULL, " +
                "status VARCHAR(32) NOT NULL" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;";
    }

    @Override
    protected String getCreateMutesTableQuery() {
        return "CREATE TABLE IF NOT EXISTS mutes (" +
                "uuid VARCHAR(36) PRIMARY KEY, " +
                "expires_at BIGINT NOT NULL, " +
                "reason TEXT" +
                ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;";
    }
}
