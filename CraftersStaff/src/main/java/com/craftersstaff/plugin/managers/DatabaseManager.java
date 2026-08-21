package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.AsyncHelper;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.Bukkit;

import java.io.File;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;

@Singleton
public class DatabaseManager {

    private final CraftersStaffPlugin plugin;
    private HikariDataSource dataSource;
    private final boolean isMySQL;
    private AsyncHelper asyncHelper;

    @Inject
    public DatabaseManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        this.isMySQL = plugin.getConfig().getString("database.type", "SQLITE").equalsIgnoreCase("MYSQL");
        connect();
        createTables();
        // AsyncHelper se inicializa después del Guice, lo obtenemos del injector directamente
        this.asyncHelper = null;
    }

    public void setAsyncHelper(AsyncHelper asyncHelper) {
        this.asyncHelper = asyncHelper;
    }

    private void connect() {
        HikariConfig config = new HikariConfig();
        
        if (isMySQL) {
            String host = plugin.getConfig().getString("database.mysql.host", "localhost");
            int port = plugin.getConfig().getInt("database.mysql.port", 3306);
            String database = plugin.getConfig().getString("database.mysql.database", "craftersstaff");
            String username = plugin.getConfig().getString("database.mysql.username", "root");
            String password = plugin.getConfig().getString("database.mysql.password", "");
            
            config.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database + "?useSSL=false&autoReconnect=true");
            config.setUsername(username);
            config.setPassword(password);
        } else {
            File dbFile = new File(plugin.getDataFolder(), "database.db");
            config.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
        }

        config.setMaximumPoolSize(10);
        config.setMinimumIdle(2);
        config.setConnectionTimeout(10000); // 10 seconds
        config.setIdleTimeout(600000); // 10 minutes
        config.setMaxLifetime(1800000); // 30 minutes
        
        if (isMySQL) {
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
        }

        try {
            this.dataSource = new HikariDataSource(config);
            plugin.getLogger().info("Successfully connected to the database using HikariCP.");
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to initialize HikariCP connection pool!", e);
        }
    }

    private void createTables() {
        if (dataSource == null) return;
        
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            String autoInc = isMySQL ? "id INT PRIMARY KEY AUTO_INCREMENT" : "id INTEGER PRIMARY KEY AUTOINCREMENT";
            
            stmt.execute("CREATE TABLE IF NOT EXISTS staff_logs (" + autoInc + "," +
                    "player_uuid VARCHAR(36) NOT NULL," +
                    "player_name VARCHAR(32) NOT NULL," +
                    "action VARCHAR(64) NOT NULL," +
                    "details TEXT," +
                    "timestamp BIGINT NOT NULL)");

            stmt.execute("CREATE TABLE IF NOT EXISTS staff_notes (" + autoInc + "," +
                    "staff_uuid VARCHAR(36) NOT NULL," +
                    "target_uuid VARCHAR(36) NOT NULL," +
                    "note TEXT NOT NULL," +
                    "timestamp BIGINT NOT NULL)");

            stmt.execute("CREATE TABLE IF NOT EXISTS staff_data (" +
                    "uuid VARCHAR(36) PRIMARY KEY," +
                    "staff_mode BOOLEAN DEFAULT 0," +
                    "vanish_mode BOOLEAN DEFAULT 0," +
                    "freeze_mode BOOLEAN DEFAULT 0," +
                    "server_name VARCHAR(64) DEFAULT '')");

            ensureColumnExists(stmt, "staff_data", "server_name", "VARCHAR(64) DEFAULT ''");

            stmt.execute("CREATE TABLE IF NOT EXISTS stafflog_tokens (" + autoInc + "," +
                    "player_uuid VARCHAR(36) NOT NULL," +
                    "player_name VARCHAR(32) NOT NULL," +
                    "token VARCHAR(64) NOT NULL UNIQUE," +
                    "server_type VARCHAR(20) NOT NULL," +
                    "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP," +
                    "expires_at TIMESTAMP NOT NULL)");

            plugin.getLogger().info("Database tables verified!");
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Error while creating tables", e);
        }
    }

    private void ensureColumnExists(Statement stmt, String table, String column, String definition) {
        try {
            stmt.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
        } catch (SQLException ignored) {
            // Ignored, column probably exists
        }
    }

    public boolean isMySQL() {
        return isMySQL;
    }

    public boolean isConfigured() {
        return dataSource != null && !dataSource.isClosed();
    }

    public boolean isConnected() {
        return isConfigured();
    }

    public CompletableFuture<Void> logAction(String uuid, String name, String action, String details) {
        if (dataSource == null) return CompletableFuture.completedFuture(null);

        Runnable task = () -> {
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                    "INSERT INTO staff_logs (player_uuid, player_name, action, details, timestamp) VALUES (?, ?, ?, ?, ?)")) {
                stmt.setString(1, uuid);
                stmt.setString(2, name);
                stmt.setString(3, action);
                stmt.setString(4, details);
                stmt.setLong(5, System.currentTimeMillis());
                stmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Error while saving log", e);
            }
        };

        if (asyncHelper != null) return asyncHelper.runAsync("DB-logAction", task);
        return CompletableFuture.runAsync(task);
    }

    public CompletableFuture<Void> savePlayerDataAsync(String uuid, boolean staffMode, boolean vanishMode, boolean freezeMode, String serverName) {
        if (dataSource == null) return CompletableFuture.completedFuture(null);
        
        return CompletableFuture.runAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                    "REPLACE INTO staff_data (uuid, staff_mode, vanish_mode, freeze_mode, server_name) VALUES (?, ?, ?, ?, ?)")) {
                stmt.setString(1, uuid);
                stmt.setBoolean(2, staffMode);
                stmt.setBoolean(3, vanishMode);
                stmt.setBoolean(4, freezeMode);
                stmt.setString(5, serverName == null ? "" : serverName);
                stmt.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Error while saving player data", e);
            }
        });
    }

    public CompletableFuture<Void> savePlayerDataAsync(String uuid, boolean staffMode, boolean vanishMode, boolean freezeMode) {
        String serverName = plugin.getConfigManager() != null ? 
            plugin.getConfigManager().getConfig("config").getString("settings.server-name", Bukkit.getServer().getName()) : 
            Bukkit.getServer().getName();
        return savePlayerDataAsync(uuid, staffMode, vanishMode, freezeMode, serverName);
    }
    
    // For legacy sync calls (try to avoid using this on main thread)
    public void savePlayerData(String uuid, boolean staffMode, boolean vanishMode, boolean freezeMode) {
        savePlayerDataAsync(uuid, staffMode, vanishMode, freezeMode).join();
    }

    public void savePlayerData(String uuid, boolean staffMode, boolean vanishMode, boolean freezeMode, String serverName) {
        savePlayerDataAsync(uuid, staffMode, vanishMode, freezeMode, serverName).join();
    }

    public CompletableFuture<Void> loadPlayerData(String uuid, StaffManager manager) {
        if (dataSource == null) return CompletableFuture.completedFuture(null);
        
        return CompletableFuture.runAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                    "SELECT staff_mode, vanish_mode, freeze_mode FROM staff_data WHERE uuid = ?")) {
                stmt.setString(1, uuid);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        boolean staffMode = rs.getBoolean("staff_mode");
                        boolean vanishMode = rs.getBoolean("vanish_mode");
                        boolean freezeMode = rs.getBoolean("freeze_mode");
                        
                        // Callback to main thread to apply changes
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            org.bukkit.entity.Player player = Bukkit.getPlayer(java.util.UUID.fromString(uuid));
                            if (player != null) {
                                if (staffMode) manager.setStaffMode(player, true);
                                if (vanishMode) manager.setVanished(player, true, true);
                                if (freezeMode) manager.setFrozen(player, true);
                            }
                        });
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Error while loading player data", e);
            }
        });
    }

    public CompletableFuture<StaffState> loadStaffState(String uuid) {
        if (dataSource == null) return CompletableFuture.completedFuture(null);
        
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                    "SELECT staff_mode, vanish_mode, freeze_mode, server_name FROM staff_data WHERE uuid = ?")) {
                stmt.setString(1, uuid);
                try (ResultSet rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        return new StaffState(
                                rs.getBoolean("staff_mode"),
                                rs.getBoolean("vanish_mode"),
                                rs.getBoolean("freeze_mode"),
                                rs.getString("server_name")
                        );
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Error loading staff state", e);
            }
            return null;
        });
    }

    public CompletableFuture<Void> cleanOldData() {
        if (dataSource == null) return CompletableFuture.completedFuture(null);
        
        return CompletableFuture.runAsync(() -> {
            long thirtyDaysAgo = System.currentTimeMillis() - (30L * 24L * 60L * 60L * 1000L);
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                    "DELETE FROM staff_logs WHERE timestamp < ?")) {
                stmt.setLong(1, thirtyDaysAgo);
                int deleted = stmt.executeUpdate();
                if (deleted > 0) {
                    plugin.getLogger().info("Cleanup: " + deleted + " old logs removed");
                }
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Error while cleaning data", e);
            }
        });
    }

    public CompletableFuture<List<StaffLogEntry>> getStaffLogs(int limit, int offset) {
        if (dataSource == null) return CompletableFuture.completedFuture(new ArrayList<>());
        
        return CompletableFuture.supplyAsync(() -> {
            List<StaffLogEntry> logs = new ArrayList<>();
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                    "SELECT id, player_uuid, player_name, action, details, timestamp FROM staff_logs ORDER BY timestamp DESC LIMIT ? OFFSET ?")) {
                stmt.setInt(1, limit);
                stmt.setInt(2, offset);
                try (ResultSet rs = stmt.executeQuery()) {
                    while (rs.next()) {
                        logs.add(new StaffLogEntry(
                            rs.getInt("id"),
                            rs.getString("player_uuid"),
                            rs.getString("player_name"),
                            rs.getString("action"),
                            rs.getString("details"),
                            rs.getLong("timestamp")
                        ));
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().log(Level.SEVERE, "Error fetching staff logs", e);
            }
            return logs;
        });
    }

    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            plugin.getLogger().info("HikariCP connection pool closed.");
        }
    }

    public static class StaffLogEntry {
        private final int id;
        private final String playerUuid;
        private final String playerName;
        private final String action;
        private final String details;
        private final long timestamp;

        public StaffLogEntry(int id, String playerUuid, String playerName, String action, String details, long timestamp) {
            this.id = id;
            this.playerUuid = playerUuid;
            this.playerName = playerName;
            this.action = action;
            this.details = details;
            this.timestamp = timestamp;
        }

        public int getId() { return id; }
        public String getPlayerUuid() { return playerUuid; }
        public String getPlayerName() { return playerName; }
        public String getAction() { return action; }
        public String getDetails() { return details; }
        public long getTimestamp() { return timestamp; }
    }

    public static class StaffState {
        public final boolean staffMode;
        public final boolean vanishMode;
        public final boolean freezeMode;
        public final String serverName;

        public StaffState(boolean staffMode, boolean vanishMode, boolean freezeMode, String serverName) {
            this.staffMode = staffMode;
            this.vanishMode = vanishMode;
            this.freezeMode = freezeMode;
            this.serverName = serverName == null ? "" : serverName;
        }
    }
}
