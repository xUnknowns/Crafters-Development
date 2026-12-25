package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.gate.RustAuthRepository;
import dev.xunknown.crafterslogin.models.PlayerAccount;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.util.List;

/**
 * Database snapshot/export helper backed by CraftersLogin's Rust store.
 *
 * <p>With persistence delegated to CraftersGate's native SQLite/MySQL engine, live
 * database reads come from {@link RustAuthRepository}. This service exports all accounts
 * to an external JDBC MySQL target or a local backup SQLite/JSON snapshot without
 * bundling HikariCP or H2 inside the plugin JAR.</p>
 */
public class DatabaseMigrationService {

    private final CraftersLogin plugin;

    public DatabaseMigrationService(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public MigrationResult migrateCurrentDatabase() throws Exception {
        DatabaseManager source = plugin.getDatabase();
        String sourceType = plugin.getConfig().getString("database.type", "SQLITE").toUpperCase();
        String targetType = plugin.getConfig().getString("database.migration-target.type", "").toLowerCase().trim();

        if (targetType.isEmpty()) {
            throw new IllegalStateException("database.migration-target.type is empty");
        }
        if (sourceType.equalsIgnoreCase(targetType)) {
            throw new IllegalStateException("Source and target database types are identical (" + sourceType + ").");
        }

        List<PlayerAccount> accounts = source.getAllAccounts();
        int sessionsCount = source instanceof RustAuthRepository rustRepo ? rustRepo.getSessionCount() : 0;

        if ("mysql".equals(targetType)) {
            int exported = exportToMysql(accounts);
            return new MigrationResult(sourceType, "MYSQL", exported, sessionsCount);
        }

        // Export JSON backup snapshot for SQLite/portable inspection
        Path exportPath = plugin.getDataFolder().toPath().resolve("migration-export-" + System.currentTimeMillis() + ".json");
        com.google.gson.Gson gson = new com.google.gson.GsonBuilder().setPrettyPrinting().create();
        Files.writeString(exportPath, gson.toJson(accounts), StandardCharsets.UTF_8);
        return new MigrationResult(sourceType, targetType.toUpperCase() + " (" + exportPath.getFileName() + ")", accounts.size(), sessionsCount);
    }

    public MigrationStatus getMigrationStatus() throws Exception {
        DatabaseManager source = plugin.getDatabase();
        String sourceType = plugin.getConfig().getString("database.type", "SQLITE").toUpperCase();
        String targetType = plugin.getConfig().getString("database.migration-target.type", "MYSQL").toUpperCase();
        int totalAccounts = source.getAccountCount();
        int sessions = source instanceof RustAuthRepository rustRepo ? rustRepo.getSessionCount() : 0;
        return new MigrationStatus(sourceType, targetType, totalAccounts, sessions, totalAccounts == 0);
    }

    private int exportToMysql(List<PlayerAccount> accounts) throws Exception {
        String host = plugin.getConfig().getString("database.migration-target.mysql.host", "localhost");
        int port = plugin.getConfig().getInt("database.migration-target.mysql.port", 3306);
        String name = plugin.getConfig().getString("database.migration-target.mysql.name", "crafterslogin");
        String user = plugin.getConfig().getString("database.migration-target.mysql.username", "root");
        String password = plugin.getConfig().getString("database.migration-target.mysql.password", "");
        boolean useSsl = plugin.getConfig().getBoolean("database.migration-target.mysql.useSSL", false);

        String url = "jdbc:mysql://" + host + ":" + port + "/" + name + "?useSSL=" + useSsl + "&serverTimezone=UTC";
        try (Connection conn = DriverManager.getConnection(url, user, password);
             PreparedStatement stmt = conn.prepareStatement(
                     "INSERT IGNORE INTO crafterslogin_accounts "
                             + "(username, username_lower, offline_uuid, mojang_uuid, password, premium, email, "
                             + "last_ip, registration_ip, auto_login_enabled, auto_login_until, last_seen, "
                             + "registration_date, total_logins, failed_attempts, settings, totp_secret, secret_answer) "
                             + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            int count = 0;
            for (PlayerAccount acc : accounts) {
                stmt.setString(1, acc.getUsername());
                stmt.setString(2, acc.getUsernameLower());
                stmt.setString(3, acc.getOfflineUuid() != null ? acc.getOfflineUuid().toString() : "");
                stmt.setString(4, acc.getMojangUuid() != null ? acc.getMojangUuid().toString() : null);
                stmt.setString(5, acc.getPassword());
                stmt.setBoolean(6, acc.isPremium());
                stmt.setString(7, acc.getEmail());
                stmt.setString(8, acc.getLastIp());
                stmt.setString(9, acc.getRegistrationIp());
                stmt.setBoolean(10, acc.isAutoLoginEnabled());
                stmt.setLong(11, acc.getAutoLoginUntil());
                stmt.setLong(12, acc.getLastSeen());
                stmt.setLong(13, acc.getRegistrationDate());
                stmt.setInt(14, acc.getTotalLogins());
                stmt.setInt(15, acc.getFailedAttempts());
                stmt.setString(16, acc.getSettings());
                stmt.setString(17, acc.getTotpSecret());
                stmt.setString(18, acc.getSecretAnswer());
                stmt.addBatch();
                count++;
            }
            stmt.executeBatch();
            return count;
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

        public String getSourceType() { return sourceType; }
        public String getTargetType() { return targetType; }
        public int getMigratedAccounts() { return migratedAccounts; }
        public int getMigratedSessions() { return migratedSessions; }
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

        public String getSourceType() { return sourceType; }
        public String getTargetType() { return targetType; }
        public int getTargetAccounts() { return targetAccounts; }
        public int getTargetSessions() { return targetSessions; }
        public boolean isTargetEmpty() { return targetEmpty; }
    }
}
