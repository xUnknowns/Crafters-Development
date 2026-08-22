package dev.xunknown.crafterslogin.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.models.SessionData;
import org.bukkit.configuration.ConfigurationSection;

import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class MySQLDatabase extends AbstractDatabase {
    private HikariDataSource dataSource;
    private final String configPath;

    public MySQLDatabase(CraftersLogin plugin) {
        this(plugin, "database.mysql");
    }

    public MySQLDatabase(CraftersLogin plugin, String configPath) {
        super(plugin);
        this.configPath = configPath;
    }

    @Override
    public void connect() throws SQLException {
        ConfigurationSection dbConfig = plugin.getConfig().getConfigurationSection(configPath);
        if (dbConfig == null) {
            throw new SQLException("MySQL configuration not found");
        }

        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(String.format("jdbc:mysql://%s:%d/%s",
            dbConfig.getString("host", "localhost"),
            dbConfig.getInt("port", 3306),
            dbConfig.getString("name", "crafterslogin")));
        config.setUsername(dbConfig.getString("username", "root"));
        config.setPassword(dbConfig.getString("password", ""));
        config.setMaximumPoolSize(dbConfig.getInt("pool.maximum-pool-size", 10));
        config.setMinimumIdle(dbConfig.getInt("pool.minimum-idle", 5));
        config.setMaxLifetime(dbConfig.getLong("pool.maximum-lifetime", 1800000));
        config.setConnectionTimeout(dbConfig.getLong("pool.connection-timeout", 5000));
        config.addDataSourceProperty("cachePrepStmts", "true");
        config.addDataSourceProperty("prepStmtCacheSize", "250");
        config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");

        if (!dbConfig.getBoolean("useSSL", false)) {
            config.addDataSourceProperty("useSSL", "false");
        }

        dataSource = new HikariDataSource(config);
        plugin.getLogger().info("Connected to MySQL database");
    }

    @Override
    public void disconnect() throws SQLException {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            plugin.getLogger().info("Disconnected from MySQL database");
        }
    }

    @Override
    public Connection getConnection() throws SQLException {
        if (dataSource == null || dataSource.isClosed()) {
            connect();
        }
        return dataSource.getConnection();
    }

    @Override
    public void createTables() throws SQLException {
        // Adjust SQL for MySQL (use AUTO_INCREMENT instead of generated always)
        Connection conn = null;
        PreparedStatement stmt1 = null;
        PreparedStatement stmt2 = null;
        Statement idxStmt = null;

        try {
            conn = getConnection();

            stmt1 = conn.prepareStatement("""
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
                  banned BOOLEAN DEFAULT FALSE,
                  ban_reason VARCHAR(255),
                  settings TEXT
                )
                """);
            stmt1.execute();

            stmt2 = conn.prepareStatement("""
                CREATE TABLE IF NOT EXISTS crafterslogin_sessions (
                  uuid VARCHAR(36) PRIMARY KEY,
                  session_token VARCHAR(36) NOT NULL,
                  ip VARCHAR(45) NOT NULL,
                  created_at BIGINT NOT NULL,
                  expires_at BIGINT NOT NULL
                )
                """);
            stmt2.execute();

            // Create indexes
            idxStmt = conn.createStatement();
            idxStmt.execute("CREATE INDEX IF NOT EXISTS idx_accounts_username ON crafterslogin_accounts(username_lower)");
            idxStmt.execute("CREATE INDEX IF NOT EXISTS idx_accounts_ip ON crafterslogin_accounts(last_ip)");
            idxStmt.execute("CREATE INDEX IF NOT EXISTS idx_sessions_expires ON crafterslogin_sessions(expires_at)");

            plugin.getLogger().info("MySQL database tables created successfully");
        } finally {
            closeQuietly(stmt1, stmt2, idxStmt, conn);
        }
    }

    @Override
    public void createAccount(PlayerAccount account) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("""
                INSERT INTO crafterslogin_accounts
                (username, username_lower, offline_uuid, mojang_uuid, password, premium, email,
                 last_ip, registration_ip, auto_login_enabled, auto_login_until, last_seen, registration_date, total_logins, failed_attempts, settings, totp_secret, secret_answer)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """);

            stmt.setString(1, account.getUsername());
            stmt.setString(2, account.getUsernameLower());
            stmt.setString(3, account.getOfflineUuid().toString());
            stmt.setString(4, account.getMojangUuid() != null ? account.getMojangUuid().toString() : null);
            stmt.setString(5, account.getPassword());
            stmt.setBoolean(6, account.isPremium());
            stmt.setString(7, account.getEmail());
            stmt.setString(8, account.getLastIp());
            stmt.setString(9, account.getRegistrationIp());
            stmt.setBoolean(10, account.isAutoLoginEnabled());
            stmt.setLong(11, account.getAutoLoginUntil());
            stmt.setLong(12, account.getLastSeen());
            stmt.setLong(13, account.getRegistrationDate());
            stmt.setInt(14, account.getTotalLogins());
            stmt.setInt(15, account.getFailedAttempts());
            stmt.setString(16, account.getSettings());
            stmt.setString(17, account.getTotpSecret());
            stmt.setString(18, account.getSecretAnswer());

            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void updateAccount(PlayerAccount account) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("""
                UPDATE crafterslogin_accounts SET
                username = ?, username_lower = ?, offline_uuid = ?, mojang_uuid = ?, password = ?,
                premium = ?, email = ?, last_ip = ?, registration_ip = ?, auto_login_enabled = ?, auto_login_until = ?, last_seen = ?,
                registration_date = ?, total_logins = ?, failed_attempts = ?, settings = ?, totp_secret = ?, secret_answer = ?
                WHERE offline_uuid = ?
                """);

            stmt.setString(1, account.getUsername());
            stmt.setString(2, account.getUsernameLower());
            stmt.setString(3, account.getOfflineUuid().toString());
            stmt.setString(4, account.getMojangUuid() != null ? account.getMojangUuid().toString() : null);
            stmt.setString(5, account.getPassword());
            stmt.setBoolean(6, account.isPremium());
            stmt.setString(7, account.getEmail());
            stmt.setString(8, account.getLastIp());
            stmt.setString(9, account.getRegistrationIp());
            stmt.setBoolean(10, account.isAutoLoginEnabled());
            stmt.setLong(11, account.getAutoLoginUntil());
            stmt.setLong(12, account.getLastSeen());
            stmt.setLong(13, account.getRegistrationDate());
            stmt.setInt(14, account.getTotalLogins());
            stmt.setInt(15, account.getFailedAttempts());
            stmt.setString(16, account.getSettings());
            stmt.setString(17, account.getTotpSecret());
            stmt.setString(18, account.getSecretAnswer());
            stmt.setString(19, account.getOfflineUuid().toString());

            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void deleteAccount(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("DELETE FROM crafterslogin_accounts WHERE offline_uuid = ?");
            stmt.setString(1, uuid.toString());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public Optional<PlayerAccount> getAccountByUuid(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT * FROM crafterslogin_accounts WHERE offline_uuid = ? OR mojang_uuid = ?");
            stmt.setString(1, uuid.toString());
            stmt.setString(2, uuid.toString());
            rs = stmt.executeQuery();

            if (rs.next()) {
                return Optional.of(mapResultSetToAccount(rs));
            }
            return Optional.empty();
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public Optional<PlayerAccount> getAccountByUsername(String username) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT * FROM crafterslogin_accounts WHERE username_lower = ?");
            stmt.setString(1, username.toLowerCase());
            rs = stmt.executeQuery();

            if (rs.next()) {
                return Optional.of(mapResultSetToAccount(rs));
            }
            return Optional.empty();
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public List<PlayerAccount> getAccountsByIp(String ip) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;
        List<PlayerAccount> accounts = new ArrayList<>();

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT * FROM crafterslogin_accounts WHERE registration_ip = ? OR last_ip = ?");
            stmt.setString(1, ip);
            stmt.setString(2, ip);
            rs = stmt.executeQuery();

            while (rs.next()) {
                accounts.add(mapResultSetToAccount(rs));
            }
            return accounts;
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public int getAccountCountByIp(String ip) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT COUNT(*) FROM crafterslogin_accounts WHERE registration_ip = ? OR last_ip = ?");
            stmt.setString(1, ip);
            stmt.setString(2, ip);
            rs = stmt.executeQuery();

            if (rs.next()) {
                return rs.getInt(1);
            }
            return 0;
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public int getAccountCount() throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT COUNT(*) FROM crafterslogin_accounts");
            rs = stmt.executeQuery();

            if (rs.next()) {
                return rs.getInt(1);
            }
            return 0;
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public int getPremiumAccountCount() throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT COUNT(*) FROM crafterslogin_accounts WHERE premium = TRUE");
            rs = stmt.executeQuery();

            if (rs.next()) {
                return rs.getInt(1);
            }
            return 0;
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public List<PlayerAccount> getAllAccounts() throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;
        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT * FROM crafterslogin_accounts ORDER BY last_seen DESC");
            rs = stmt.executeQuery();
            List<PlayerAccount> accounts = new ArrayList<>();
            while (rs.next()) accounts.add(mapResultSetToAccount(rs));
            return accounts;
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public void incrementFailedAttempts(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("UPDATE crafterslogin_accounts SET failed_attempts = failed_attempts + 1 WHERE offline_uuid = ? OR mojang_uuid = ?");
            stmt.setString(1, uuid.toString());
            stmt.setString(2, uuid.toString());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void resetFailedAttempts(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("UPDATE crafterslogin_accounts SET failed_attempts = 0 WHERE offline_uuid = ? OR mojang_uuid = ?");
            stmt.setString(1, uuid.toString());
            stmt.setString(2, uuid.toString());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void updateLastSeen(UUID uuid, String ip) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("UPDATE crafterslogin_accounts SET last_seen = ?, last_ip = ? WHERE offline_uuid = ? OR mojang_uuid = ?");
            stmt.setLong(1, System.currentTimeMillis());
            stmt.setString(2, ip);
            stmt.setString(3, uuid.toString());
            stmt.setString(4, uuid.toString());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void updateTotalLogins(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("UPDATE crafterslogin_accounts SET total_logins = total_logins + 1 WHERE offline_uuid = ? OR mojang_uuid = ?");
            stmt.setString(1, uuid.toString());
            stmt.setString(2, uuid.toString());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void createSession(SessionData session) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("""
                INSERT INTO crafterslogin_sessions (uuid, session_token, ip, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?)
                ON DUPLICATE KEY UPDATE
                session_token = VALUES(session_token),
                ip = VALUES(ip),
                created_at = VALUES(created_at),
                expires_at = VALUES(expires_at)
                """);
            stmt.setString(1, session.getUuid().toString());
            stmt.setString(2, session.getSessionToken());
            stmt.setString(3, session.getIp());
            stmt.setLong(4, session.getCreatedAt());
            stmt.setLong(5, session.getExpiresAt());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public void deleteSession(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("DELETE FROM crafterslogin_sessions WHERE uuid = ?");
            stmt.setString(1, uuid.toString());
            stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    @Override
    public Optional<SessionData> getSession(UUID uuid) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;
        ResultSet rs = null;

        try {
            conn = getConnection();
            stmt = conn.prepareStatement("SELECT * FROM crafterslogin_sessions WHERE uuid = ? AND expires_at > ?");
            stmt.setString(1, uuid.toString());
            stmt.setLong(2, System.currentTimeMillis());
            rs = stmt.executeQuery();

            if (rs.next()) {
                return Optional.of(mapResultSetToSession(rs));
            }
            return Optional.empty();
        } finally {
            closeQuietly(rs, stmt, conn);
        }
    }

    @Override
    public int purgeInactiveAccounts(int days) throws SQLException {
        Connection conn = null;
        PreparedStatement stmt = null;

        try {
            conn = getConnection();
            long cutoff = System.currentTimeMillis() - (days * 86400000L);
            stmt = conn.prepareStatement("DELETE FROM crafterslogin_accounts WHERE last_seen < ?");
            stmt.setLong(1, cutoff);
            return stmt.executeUpdate();
        } finally {
            closeQuietly(stmt, conn);
        }
    }

    private PlayerAccount mapResultSetToAccount(ResultSet rs) throws SQLException {
        PlayerAccount account = new PlayerAccount();
        account.setId(rs.getInt("id"));
        account.setUsername(rs.getString("username"));
        account.setUsernameLower(rs.getString("username_lower"));

        String offlineUuid = rs.getString("offline_uuid");
        if (offlineUuid != null) {
            account.setOfflineUuid(UUID.fromString(offlineUuid));
        }

        String mojangUuid = rs.getString("mojang_uuid");
        if (mojangUuid != null) {
            account.setMojangUuid(UUID.fromString(mojangUuid));
        }

        account.setPassword(rs.getString("password"));
        account.setPremium(rs.getBoolean("premium"));
        account.setEmail(rs.getString("email"));
        account.setLastIp(rs.getString("last_ip"));
        account.setAutoLoginEnabled(rs.getBoolean("auto_login_enabled"));
        account.setAutoLoginUntil(rs.getLong("auto_login_until"));
        account.setRegistrationIp(rs.getString("registration_ip"));
        account.setLastSeen(rs.getLong("last_seen"));
        account.setRegistrationDate(rs.getLong("registration_date"));
        account.setTotalLogins(rs.getInt("total_logins"));
        account.setFailedAttempts(rs.getInt("failed_attempts"));
        account.setSettings(rs.getString("settings"));
        account.setTotpSecret(rs.getString("totp_secret"));
        account.setSecretAnswer(rs.getString("secret_answer"));
        return account;
    }

    private SessionData mapResultSetToSession(ResultSet rs) throws SQLException {
        return new SessionData(
            UUID.fromString(rs.getString("uuid")),
            rs.getString("session_token"),
            rs.getString("ip"),
            rs.getLong("created_at"),
            rs.getLong("expires_at")
        );
    }
}
