package com.craftersstaff.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public class DatabaseManager {
    
    private final CraftersStaffPlugin plugin;
    private Connection connection;
    
    public DatabaseManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }
    
    public boolean connect() {
        try {
            String sqlitePath = plugin.getDataFolder().getAbsolutePath() + "/staff.db";
            String url = "jdbc:sqlite:" + sqlitePath;
            connection = DriverManager.getConnection(url);
            
            createTables();
            return true;
        } catch (SQLException e) {
            plugin.getLogger().warning("Error conectando a la base de datos: " + e.getMessage());
            return false;
        }
    }
    
    public void disconnect() {
        try {
            if (connection != null && !connection.isClosed()) {
                connection.close();
            }
        } catch (SQLException e) {
            plugin.getLogger().warning("Error cerrando la conexión: " + e.getMessage());
        }
    }
    
    public void close() {
        disconnect();
    }
    
    public Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            connect();
        }
        return connection;
    }
    
    private void createTables() throws SQLException {
        String tokensTable = "CREATE TABLE IF NOT EXISTS stafflog_tokens (" +
            "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "player_uuid TEXT NOT NULL, " +
            "player_name TEXT NOT NULL, " +
            "token TEXT NOT NULL UNIQUE, " +
            "server_type TEXT NOT NULL, " +
            "created_at DATETIME DEFAULT CURRENT_TIMESTAMP, " +
            "expires_at DATETIME NOT NULL" +
            ")";
            
        try (Statement stmt = getConnection().createStatement()) {
            stmt.execute(tokensTable);
            plugin.getLogger().info("Tabla stafflog_tokens creada o verificada");
        }
    }
}
