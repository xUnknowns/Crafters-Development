package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.logging.Level;

public abstract class AbstractDatabase implements DatabaseManager {
    protected final CraftersLogin plugin;

    public AbstractDatabase(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    protected void closeQuietly(AutoCloseable... closeables) {
        for (AutoCloseable closeable : closeables) {
            if (closeable != null) {
                try {
                    closeable.close();
                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "Error closing resource", e);
                }
            }
        }
    }

    protected String getAccountsTableSql() {
        return """
            CREATE TABLE IF NOT EXISTS crafterslogin_accounts (
              id INT AUTO_INCREMENT PRIMARY KEY,
              username VARCHAR(16) NOT NULL,
              username_lower VARCHAR(16) NOT NULL UNIQUE,
              offline_uuid VARCHAR(36) NOT NULL UNIQUE,
              mojang_uuid VARCHAR(36),
              password VARCHAR(255),
              premium BOOLEAN DEFAULT FALSE,
              email VARCHAR(255),
                            last_ip VARCHAR(45),
              registration_ip VARCHAR(45),
                            auto_login_enabled BOOLEAN DEFAULT FALSE,
                            auto_login_until BIGINT DEFAULT 0,
              last_seen BIGINT,
              registration_date BIGINT,
              total_logins INT DEFAULT 0,
              failed_attempts INT DEFAULT 0,
              settings TEXT,
              totp_secret VARCHAR(32),
              secret_answer VARCHAR(255)
            )
            """;
    }

    protected String getSessionsTableSql() {
        return """
            CREATE TABLE IF NOT EXISTS crafterslogin_sessions (
              uuid VARCHAR(36) PRIMARY KEY,
              session_token VARCHAR(36) NOT NULL,
              ip VARCHAR(45) NOT NULL,
              created_at BIGINT NOT NULL,
              expires_at BIGINT NOT NULL
            )
            """;
    }

    @Override
    public void createTables() throws SQLException {
        Connection conn = null;
        PreparedStatement stmt1 = null;
        PreparedStatement stmt2 = null;

        try {
            conn = getConnection();
            stmt1 = conn.prepareStatement(getAccountsTableSql());
            stmt1.execute();

            stmt2 = conn.prepareStatement(getSessionsTableSql());
            stmt2.execute();

            plugin.getLogger().info("Database tables created successfully");

            // Safe column additions for older databases
            try (PreparedStatement alterStmt = conn.prepareStatement("ALTER TABLE crafterslogin_accounts ADD COLUMN totp_secret VARCHAR(32)")) {
                alterStmt.execute();
            } catch (SQLException ignored) {}
            
            try (PreparedStatement alterStmt2 = conn.prepareStatement("ALTER TABLE crafterslogin_accounts ADD COLUMN secret_answer VARCHAR(255)")) {
                alterStmt2.execute();
            } catch (SQLException ignored) {}
        } finally {
            closeQuietly(stmt1, stmt2, conn);
        }
    }
}
