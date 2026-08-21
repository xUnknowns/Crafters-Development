package dev.crafters.ads.storage;

import com.zaxxer.hikari.HikariConfig;
import dev.crafters.ads.CraftersAds;

import java.io.File;

public class SQLiteDatabase extends HikariDatabase {

    public SQLiteDatabase(CraftersAds plugin) {
        super(plugin);
    }

    @Override
    protected HikariConfig getHikariConfig() {
        HikariConfig config = new HikariConfig();
        File dataFolder = new File(plugin.getDataFolder(), "ads.db");
        if (!dataFolder.getParentFile().exists()) {
            dataFolder.getParentFile().mkdirs();
        }
        
        config.setJdbcUrl("jdbc:sqlite:" + dataFolder);
        config.setDriverClassName("org.sqlite.JDBC");
        config.setPoolName("CraftersAds-SQLite");
        config.setMaximumPoolSize(1); // SQLite is file based, best to use 1 connection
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
                ");";
    }

    @Override
    protected String getCreateMutesTableQuery() {
        return "CREATE TABLE IF NOT EXISTS mutes (" +
                "uuid VARCHAR(36) PRIMARY KEY, " +
                "expires_at BIGINT NOT NULL, " +
                "reason TEXT" +
                ");";
    }
}

