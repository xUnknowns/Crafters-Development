package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * Manual database migration service.
 *
 * Flow:
 * - source database = currently configured live database
 * - target database = database.migration-target.* in config.yml
 * - target must be empty before migration starts
 */
public class DatabaseMigrationService {
    private final CraftersLogin plugin;

    public DatabaseMigrationService(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public MigrationResult migrateCurrentDatabase() throws Exception {
        DatabaseManager source = plugin.getDatabase();
        DatabaseManager target = createTargetDatabase();

        if (target == null) {
            throw new IllegalStateException("Migration target database is not configured");
        }

        String sourceType = plugin.getConfig().getString("database.type", "h2").toLowerCase();
        String targetType = plugin.getConfig().getString("database.migration-target.type", "").toLowerCase();

        if (targetType.isEmpty()) {
            throw new IllegalStateException("database.migration-target.type is empty");
        }
        if (sourceType.equals(targetType)) {
            throw new IllegalStateException("Source and target database types are the same");
        }

        try {
            target.connect();
            target.createTables();

            int targetAccounts = target.getAccountCount();
            int targetSessions = countRows(target, "crafterslogin_sessions");
            if (targetAccounts > 0 || targetSessions > 0) {
                throw new IllegalStateException("Target database is not empty");
            }

            int migratedAccounts = migrateAccounts(source, target);
            int migratedSessions = migrateSessions(source, target);

            return new MigrationResult(sourceType, targetType, migratedAccounts, migratedSessions);
        } finally {
            try {
                target.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    public MigrationStatus getMigrationStatus() throws Exception {
        DatabaseManager target = createTargetDatabase();

        if (target == null) {
            throw new IllegalStateException("Migration target database is not configured");
        }

        String sourceType = plugin.getConfig().getString("database.type", "h2").toLowerCase();
        String targetType = plugin.getConfig().getString("database.migration-target.type", "").toLowerCase();

        if (targetType.isEmpty()) {
            throw new IllegalStateException("database.migration-target.type is empty");
        }

        try {
            target.connect();
            target.createTables();

            int targetAccounts = target.getAccountCount();
            int targetSessions = countRows(target, "crafterslogin_sessions");
            boolean empty = targetAccounts == 0 && targetSessions == 0;

            return new MigrationStatus(sourceType, targetType, targetAccounts, targetSessions, empty);
        } finally {
            try {
                target.disconnect();
            } catch (Exception ignored) {
            }
        }
    }

    private DatabaseManager createTargetDatabase() {
        String type = plugin.getConfig().getString("database.migration-target.type", "").toLowerCase().trim();
        switch (type) {
            case "mysql":
                return new MySQLDatabase(plugin, "database.migration-target.mysql");
            case "h2":
                String file = plugin.getConfig().getString("database.migration-target.h2.file", "migration/crafterslogin");
                return new H2Database(plugin, file);
            default:
                return null;
        }
    }

    private int migrateAccounts(DatabaseManager source, DatabaseManager target) throws SQLException {
        String selectSql = "SELECT username, username_lower, offline_uuid, mojang_uuid, password, premium, email, last_ip, registration_ip, auto_login_enabled, auto_login_until, last_seen, registration_date, total_logins, failed_attempts, settings FROM crafterslogin_accounts";
        String insertSql = "INSERT INTO crafterslogin_accounts (username, username_lower, offline_uuid, mojang_uuid, password, premium, email, last_ip, registration_ip, auto_login_enabled, auto_login_until, last_seen, registration_date, total_logins, failed_attempts, settings) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        int count = 0;
        try (Connection sourceConn = source.getConnection();
             PreparedStatement select = sourceConn.prepareStatement(selectSql);
             ResultSet rs = select.executeQuery();
             Connection targetConn = target.getConnection();
             PreparedStatement insert = targetConn.prepareStatement(insertSql)) {

            targetConn.setAutoCommit(false);
            try {
                while (rs.next()) {
                    for (int i = 1; i <= 16; i++) {
                        insert.setObject(i, rs.getObject(i));
                    }
                    insert.addBatch();
                    count++;
                }
                insert.executeBatch();
                targetConn.commit();
            } catch (Exception e) {
                targetConn.rollback();
                throw e;
            } finally {
                targetConn.setAutoCommit(true);
            }
        }
        return count;
    }

    private int migrateSessions(DatabaseManager source, DatabaseManager target) throws SQLException {
        String selectSql = "SELECT uuid, session_token, ip, created_at, expires_at FROM crafterslogin_sessions";
        String insertSql = "INSERT INTO crafterslogin_sessions (uuid, session_token, ip, created_at, expires_at) VALUES (?, ?, ?, ?, ?)";

        int count = 0;
        try (Connection sourceConn = source.getConnection();
             PreparedStatement select = sourceConn.prepareStatement(selectSql);
             ResultSet rs = select.executeQuery();
             Connection targetConn = target.getConnection();
             PreparedStatement insert = targetConn.prepareStatement(insertSql)) {

            targetConn.setAutoCommit(false);
            try {
                while (rs.next()) {
                    for (int i = 1; i <= 5; i++) {
                        insert.setObject(i, rs.getObject(i));
                    }
                    insert.addBatch();
                    count++;
                }
                insert.executeBatch();
                targetConn.commit();
            } catch (Exception e) {
                targetConn.rollback();
                throw e;
            } finally {
                targetConn.setAutoCommit(true);
            }
        }
        return count;
    }

    private int countRows(DatabaseManager database, String table) throws SQLException {
        try (Connection conn = database.getConnection();
             PreparedStatement stmt = conn.prepareStatement("SELECT COUNT(*) FROM " + table);
             ResultSet rs = stmt.executeQuery()) {
            return rs.next() ? rs.getInt(1) : 0;
        }
    }

    public static class MigrationResult {
        private final String sourceType;
        private final String targetType;
        private final int migratedAccounts;
        private final int migratedSessions;

        public MigrationResult(String sourceType, String targetType, int migratedAccounts, int migratedSessions) {
            this.sourceType = sourceType;
            this.targetType = targetType;
            this.migratedAccounts = migratedAccounts;
            this.migratedSessions = migratedSessions;
        }

        public String getSourceType() {
            return sourceType;
        }

        public String getTargetType() {
            return targetType;
        }

        public int getMigratedAccounts() {
            return migratedAccounts;
        }

        public int getMigratedSessions() {
            return migratedSessions;
        }
    }

    public static class MigrationStatus {
        private final String sourceType;
        private final String targetType;
        private final int targetAccounts;
        private final int targetSessions;
        private final boolean targetEmpty;

        public MigrationStatus(String sourceType, String targetType, int targetAccounts, int targetSessions, boolean targetEmpty) {
            this.sourceType = sourceType;
            this.targetType = targetType;
            this.targetAccounts = targetAccounts;
            this.targetSessions = targetSessions;
            this.targetEmpty = targetEmpty;
        }

        public String getSourceType() {
            return sourceType;
        }

        public String getTargetType() {
            return targetType;
        }

        public int getTargetAccounts() {
            return targetAccounts;
        }

        public int getTargetSessions() {
            return targetSessions;
        }

        public boolean isTargetEmpty() {
            return targetEmpty;
        }
    }
}
