package dev.xunknown.crafterslogin.database;

import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.models.SessionData;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DatabaseManager {
    void connect() throws SQLException;
    void disconnect() throws SQLException;
    Connection getConnection() throws SQLException;
    void createTables() throws SQLException;

    // Player Account methods
    void createAccount(PlayerAccount account) throws SQLException;
    void updateAccount(PlayerAccount account) throws SQLException;
    void deleteAccount(UUID uuid) throws SQLException;
    Optional<PlayerAccount> getAccountByUuid(UUID uuid) throws SQLException;
    Optional<PlayerAccount> getAccountByUsername(String username) throws SQLException;
    List<PlayerAccount> getAccountsByIp(String ip) throws SQLException;
    int getAccountCountByIp(String ip) throws SQLException;
    int getAccountCount() throws SQLException;
    int getPremiumAccountCount() throws SQLException;
    List<PlayerAccount> getAllAccounts() throws SQLException;
    void incrementFailedAttempts(UUID uuid) throws SQLException;
    void resetFailedAttempts(UUID uuid) throws SQLException;
    void updateLastSeen(UUID uuid, String ip) throws SQLException;
    void updateTotalLogins(UUID uuid) throws SQLException;

    // Session methods
    void createSession(SessionData session) throws SQLException;
    void deleteSession(UUID uuid) throws SQLException;
    Optional<SessionData> getSession(UUID uuid) throws SQLException;

    // Migration
    int purgeInactiveAccounts(int days) throws SQLException;
}
