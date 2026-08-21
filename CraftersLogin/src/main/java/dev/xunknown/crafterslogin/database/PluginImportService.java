package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.utils.UUIDUtils;

import java.sql.*;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Imports player accounts from AuthMe or nLogin databases into CraftersLogin.
 *
 * <p>Supported plugins:
 * <ul>
 *   <li><b>AuthMe</b> — table {@code authme} (SHA256, SHA512, BCRYPT, ARGON2 passwords)</li>
 *   <li><b>nLogin</b> — table {@code nlogin} (BCRYPT passwords)</li>
 * </ul>
 *
 * <p>The import reads from a <em>separate</em> source connection configured by the admin
 * and writes into CraftersLogin's own active database.
 *
 * <p>Passwords that are already BCrypt-hashed are imported <strong>as-is</strong>.
 * Players with SHA/ARGON2 hashes will be imported but will need to change their password
 * on first login (the plugin will detect the hash mismatch and prompt them).
 */
public class PluginImportService {

    public enum SourcePlugin { AUTHME, NLOGIN }

    private final CraftersLogin plugin;
    private final DatabaseManager target;

    public PluginImportService(CraftersLogin plugin) {
        this.plugin = plugin;
        this.target = plugin.getDatabase();
    }

    /**
     * Runs the full import operation.
     *
     * @param sourceConn Active JDBC connection to the source database.
     * @param source     Which plugin to import from.
     * @return An {@link ImportResult} with counts of imported and skipped accounts.
     */
    public ImportResult importFrom(Connection sourceConn, SourcePlugin source) throws SQLException {
        return switch (source) {
            case AUTHME  -> importAuthMe(sourceConn);
            case NLOGIN  -> importNLogin(sourceConn);
        };
    }

    // =========================================================================
    // AuthMe importer
    // =========================================================================

    private ImportResult importAuthMe(Connection conn) throws SQLException {
        int imported = 0;
        int skipped  = 0;
        int errors   = 0;

        // AuthMe column layout: realname, password, ip, lastlogin, regdate, regip, uuid, email
        String sql = "SELECT realname, password, ip, lastlogin, regdate, regip, uuid, email FROM authme";

        try (PreparedStatement select = conn.prepareStatement(sql);
             ResultSet rs = select.executeQuery()) {

            while (rs.next()) {
                String name     = rs.getString("realname");
                String password = rs.getString("password");
                String lastIp   = rs.getString("ip");
                long   lastSeen = rs.getLong("lastlogin");
                long   regDate  = rs.getLong("regdate");
                String regIp    = rs.getString("regip");
                String uuidStr  = rs.getString("uuid");
                String email    = rs.getString("email");

                try {
                    // Skip if already exists
                    if (target.getAccountByUsername(name).isPresent()) {
                        skipped++;
                        continue;
                    }

                    UUID offlineUUID = (uuidStr != null && !uuidStr.isEmpty())
                            ? UUID.fromString(uuidStr)
                            : UUIDUtils.generateOfflineUUID(name);

                    PlayerAccount account = new PlayerAccount();
                    account.setUsername(name);
                    account.setUsernameLower(name.toLowerCase());
                    account.setOfflineUuid(offlineUUID);
                    account.setPassword(normalizeHash(password));
                    account.setLastIp(lastIp);
                    account.setRegistrationIp(regIp != null ? regIp : lastIp);
                    account.setLastSeen(lastSeen);
                    account.setRegistrationDate(regDate);
                    account.setEmail(email);
                    account.setPremium(false);

                    target.createAccount(account);
                    imported++;

                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "[Import/AuthMe] Failed to import player: " + name, e);
                    errors++;
                }
            }
        }

        return new ImportResult(SourcePlugin.AUTHME, imported, skipped, errors);
    }

    // =========================================================================
    // nLogin importer
    // =========================================================================

    private ImportResult importNLogin(Connection conn) throws SQLException {
        int imported = 0;
        int skipped  = 0;
        int errors   = 0;

        // nLogin column layout: name, password, ipAddress, regDate, lastIp, uuid
        String sql = "SELECT name, password, ipAddress, regDate, lastIp, uniqueId FROM nlogin";

        try (PreparedStatement select = conn.prepareStatement(sql);
             ResultSet rs = select.executeQuery()) {

            while (rs.next()) {
                String name     = rs.getString("name");
                String password = rs.getString("password");
                String regIp    = rs.getString("ipAddress");
                long   regDate  = rs.getLong("regDate");
                String lastIp   = rs.getString("lastIp");
                String uuidStr  = rs.getString("uniqueId");

                try {
                    if (target.getAccountByUsername(name).isPresent()) {
                        skipped++;
                        continue;
                    }

                    UUID offlineUUID = (uuidStr != null && !uuidStr.isEmpty())
                            ? UUID.fromString(uuidStr)
                            : UUIDUtils.generateOfflineUUID(name);

                    PlayerAccount account = new PlayerAccount();
                    account.setUsername(name);
                    account.setUsernameLower(name.toLowerCase());
                    account.setOfflineUuid(offlineUUID);
                    account.setPassword(normalizeHash(password));
                    account.setLastIp(lastIp != null ? lastIp : regIp);
                    account.setRegistrationIp(regIp);
                    account.setLastSeen(regDate);
                    account.setRegistrationDate(regDate);
                    account.setPremium(false);

                    target.createAccount(account);
                    imported++;

                } catch (Exception e) {
                    plugin.getLogger().log(Level.WARNING, "[Import/nLogin] Failed to import player: " + name, e);
                    errors++;
                }
            }
        }

        return new ImportResult(SourcePlugin.NLOGIN, imported, skipped, errors);
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    /**
     * AuthMe stores hashes with a prefix like "$SHA$salt$hash" or "$2a$10$...".
     * We strip the AuthMe prefix and keep only the BCrypt hash if possible.
     * Non-BCrypt hashes are kept as-is; the login system will detect the mismatch.
     */
    private String normalizeHash(String raw) {
        if (raw == null) return null;
        // BCrypt: starts with $2a$ or $2b$ — keep as-is
        if (raw.startsWith("$2a$") || raw.startsWith("$2b$") || raw.startsWith("$2y$")) {
            return raw;
        }
        // AuthMe SHA256/SHA512: "$SHA$salt$hash" or "$SHA256$..." — keep full string
        // nLogin BCRYPT is already $2a$...
        return raw;
    }

    // =========================================================================
    // Result class
    // =========================================================================

    public static class ImportResult {
        private final SourcePlugin source;
        private final int imported;
        private final int skipped;
        private final int errors;

        public ImportResult(SourcePlugin source, int imported, int skipped, int errors) {
            this.source   = source;
            this.imported = imported;
            this.skipped  = skipped;
            this.errors   = errors;
        }

        public SourcePlugin getSource()   { return source; }
        public int getImported()          { return imported; }
        public int getSkipped()           { return skipped; }
        public int getErrors()            { return errors; }

        @Override
        public String toString() {
            return String.format("[%s] Imported: %d | Skipped: %d | Errors: %d",
                    source.name(), imported, skipped, errors);
        }
    }
}
