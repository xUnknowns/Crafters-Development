package dev.xunknown.crafterslogin.gate;

import com.craftersgate.api.wire.GateDecision;
import dev.xunknown.crafterslogin.database.DatabaseManager;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.models.SessionData;
import org.bukkit.configuration.file.FileConfiguration;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * {@link DatabaseManager} backed 100% by CraftersGate's Rust SQLite/MySQL store.
 */
public final class RustAuthRepository implements DatabaseManager {

    private static final int PAGE_SIZE = 50;

    private final LoginGate gate;
    private final FileConfiguration config;
    private final Path dataDirectory;
    private volatile String cachedServerId;

    public RustAuthRepository(LoginGate gate, FileConfiguration config, Path dataDirectory) {
        this.gate = gate;
        this.config = config;
        this.dataDirectory = dataDirectory;
    }

    @Override
    public void connect() throws SQLException {
        GateDecision decision = gate.configureStore(config, dataDirectory);
        if (!decision.allowed()) {
            throw new SQLException("Rust store initialization failed: "
                    + LoginEnvelopes.extractFailureDetail(decision, decision.reason()));
        }
    }

    @Override
    public void disconnect() {
        // Native pool lifecycle is owned by CraftersGate.
    }

    @Override
    public Connection getConnection() throws SQLException {
        throw new SQLFeatureNotSupportedException(
                "Database connections are managed natively inside CraftersGate Rust core.");
    }

    @Override
    public void createTables() {
        // Schema migration runs automatically inside configureStore().
    }

    /**
     * Fetches the permanent 8-character uppercase Server ID from {@code crafterslogin_meta},
     * generating and storing it once if absent. Never written to any {@code .yml} file.
     */
    public String getOrCreateServerId() throws SQLException {
        String existing = cachedServerId;
        if (existing != null && !existing.isBlank()) {
            return existing;
        }
        GateDecision decision = gate.send(LoginEnvelopes.serverIdGetOrCreate(System.currentTimeMillis()));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to resolve server_id"));
        }
        String resolved = LoginEnvelopes.extractAckDetail(decision, "");
        if (resolved.isBlank()) {
            throw new SQLException("CraftersGate returned an empty server_id.");
        }
        cachedServerId = resolved;
        return resolved;
    }

    @Override
    public void createAccount(PlayerAccount account) throws SQLException {
        GateDecision decision = gate.send(LoginEnvelopes.accountCreate(account));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to create account"));
        }
    }

    @Override
    public void updateAccount(PlayerAccount account) throws SQLException {
        GateDecision decision = gate.send(LoginEnvelopes.accountUpdate(account));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to update account"));
        }
    }

    @Override
    public void deleteAccount(UUID uuid) throws SQLException {
        if (uuid == null) return;
        GateDecision decision = gate.send(LoginEnvelopes.accountDelete(uuid));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to delete account"));
        }
    }

    @Override
    public Optional<PlayerAccount> getAccountByUuid(UUID uuid) throws SQLException {
        if (uuid == null) return Optional.empty();
        GateDecision decision = gate.send(LoginEnvelopes.accountGetByUuid(uuid));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to look up account by UUID"));
        }
        return LoginEnvelopes.extractFirstAccount(decision);
    }

    @Override
    public Optional<PlayerAccount> getAccountByUsername(String username) throws SQLException {
        if (username == null || username.isBlank()) return Optional.empty();
        GateDecision decision = gate.send(LoginEnvelopes.accountGetByName(username));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to look up account by username"));
        }
        return LoginEnvelopes.extractFirstAccount(decision);
    }

    @Override
    public List<PlayerAccount> getAccountsByIp(String ip) throws SQLException {
        if (ip == null || ip.isBlank()) return List.of();
        GateDecision decision = gate.send(LoginEnvelopes.accountByIp(ip));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to fetch accounts by IP"));
        }
        return LoginEnvelopes.extractAccounts(decision);
    }

    @Override
    public int getAccountCountByIp(String ip) throws SQLException {
        if (ip == null || ip.isBlank()) return 0;
        GateDecision decision = gate.send(LoginEnvelopes.accountCountByIp(ip));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to count accounts by IP"));
        }
        return (int) LoginEnvelopes.extractAckValue(decision, 0L);
    }

    @Override
    public int getAccountCount() throws SQLException {
        GateDecision decision = gate.send(LoginEnvelopes.accountCounts());
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to count accounts"));
        }
        return LoginEnvelopes.extractCounts(decision).totalAccounts();
    }

    @Override
    public int getPremiumAccountCount() throws SQLException {
        GateDecision decision = gate.send(LoginEnvelopes.accountCounts());
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to count premium accounts"));
        }
        return LoginEnvelopes.extractCounts(decision).premiumAccounts();
    }

    public int getSessionCount() throws SQLException {
        GateDecision decision = gate.send(LoginEnvelopes.accountCounts());
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to count sessions"));
        }
        return LoginEnvelopes.extractCounts(decision).sessionCount();
    }

    @Override
    public List<PlayerAccount> getAllAccounts() throws SQLException {
        List<PlayerAccount> all = new ArrayList<>();
        int offset = 0;
        while (true) {
            GateDecision decision = gate.send(LoginEnvelopes.accountListPage(PAGE_SIZE, offset));
            if (!decision.allowed()) {
                throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to list accounts"));
            }
            List<PlayerAccount> page = LoginEnvelopes.extractAccounts(decision);
            all.addAll(page);
            if (page.size() < PAGE_SIZE) {
                break;
            }
            offset += PAGE_SIZE;
        }
        return all;
    }

    @Override
    public void incrementFailedAttempts(UUID uuid) throws SQLException {
        if (uuid == null) return;
        GateDecision decision = gate.send(LoginEnvelopes.accountIncrementFailed(uuid));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to increment failed attempts"));
        }
    }

    @Override
    public void resetFailedAttempts(UUID uuid) throws SQLException {
        if (uuid == null) return;
        GateDecision decision = gate.send(LoginEnvelopes.accountResetFailed(uuid));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to reset failed attempts"));
        }
    }

    @Override
    public void updateLastSeen(UUID uuid, String ip) throws SQLException {
        if (uuid == null) return;
        GateDecision decision = gate.send(
                LoginEnvelopes.accountUpdateLastSeen(uuid, ip, System.currentTimeMillis()));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to update last seen"));
        }
    }

    @Override
    public void updateTotalLogins(UUID uuid) throws SQLException {
        if (uuid == null) return;
        GateDecision decision = gate.send(LoginEnvelopes.accountIncrementLogins(uuid));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to update total logins"));
        }
    }

    @Override
    public void createSession(SessionData session) throws SQLException {
        if (session == null) return;
        GateDecision decision = gate.send(LoginEnvelopes.sessionCreate(session));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to create session"));
        }
    }

    @Override
    public void deleteSession(UUID uuid) throws SQLException {
        if (uuid == null) return;
        GateDecision decision = gate.send(LoginEnvelopes.sessionDelete(uuid));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to delete session"));
        }
    }

    @Override
    public Optional<SessionData> getSession(UUID uuid) throws SQLException {
        if (uuid == null) return Optional.empty();
        GateDecision decision = gate.send(LoginEnvelopes.sessionGet(uuid, System.currentTimeMillis()));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to load session"));
        }
        return LoginEnvelopes.extractSession(decision);
    }

    @Override
    public int purgeInactiveAccounts(int days) throws SQLException {
        long cutoff = System.currentTimeMillis() - (days * 86_400_000L);
        GateDecision decision = gate.send(LoginEnvelopes.accountPurgeInactive(cutoff));
        if (!decision.allowed()) {
            throw new SQLException(LoginEnvelopes.extractFailureDetail(decision, "Failed to purge inactive accounts"));
        }
        return (int) LoginEnvelopes.extractAckValue(decision, 0L);
    }
}
