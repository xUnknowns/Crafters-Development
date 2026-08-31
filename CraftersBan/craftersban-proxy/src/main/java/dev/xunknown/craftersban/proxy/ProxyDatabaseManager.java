package dev.xunknown.craftersban.proxy;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.network.NetworkPayload;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

public class ProxyDatabaseManager {
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final ProxyLogger logger;
    private final Path dataDirectory;
    private final ProxyConfig config;
    private HikariDataSource dataSource;
    private String activeDatabaseType;

    public ProxyDatabaseManager(ProxyLogger logger, Path dataDirectory, ProxyConfig config) {
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.config = config;
    }

    public void connect() throws SQLException {
        String requestedType = config.getDatabaseType().toLowerCase();
        try {
            connectWithType(requestedType);
        } catch (SQLException exception) {
            if (!requestedType.equals("mysql")) {
                throw exception;
            }

            logger.warn("MySQL connection failed on the proxy. Falling back to local H2 storage.");
            config.setDatabaseType("h2");
            connectWithType("h2");
        }
    }

    public void initTables() throws SQLException {
        if (dataSource == null) {
            return;
        }

        try (Connection connection = dataSource.getConnection()) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS player_ips (" +
                    "uuid VARCHAR(36) NOT NULL," +
                    "name VARCHAR(16) NOT NULL," +
                    "ip VARCHAR(45) NOT NULL," +
                    "last_seen BIGINT NOT NULL," +
                    "PRIMARY KEY (uuid, ip)" +
                    ")"
                );
            }

            try (Statement statement = connection.createStatement()) {
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS punishments (" +
                    "id INTEGER PRIMARY KEY AUTO_INCREMENT," +
                    "uuid VARCHAR(36) NOT NULL," +
                    "name VARCHAR(16) NOT NULL," +
                    "ip VARCHAR(45)," +
                    "type VARCHAR(20) NOT NULL," +
                    "reason TEXT NOT NULL," +
                    "staff_uuid VARCHAR(36) NOT NULL," +
                    "staff_name VARCHAR(16) NOT NULL," +
                    "duration BIGINT NOT NULL," +
                    "start_time BIGINT NOT NULL," +
                    "end_time BIGINT," +
                    "active BOOLEAN NOT NULL DEFAULT TRUE," +
                    "silent BOOLEAN NOT NULL DEFAULT FALSE," +
                    "server VARCHAR(64) NOT NULL," +
                    "removed_by VARCHAR(36)," +
                    "removed_at BIGINT," +
                    "typeId INTEGER NOT NULL," +
                    "source_server VARCHAR(64)," +
                    "source_punishment_id INTEGER" +
                    ")"
                );
            }

            safeExecute(connection, "ALTER TABLE punishments ADD COLUMN source_server VARCHAR(64)");
            safeExecute(connection, "ALTER TABLE punishments ADD COLUMN source_punishment_id INTEGER");
            safeExecute(connection, "CREATE INDEX IF NOT EXISTS idx_cb_proxy_source ON punishments(source_server, source_punishment_id)");
            safeExecute(connection, "CREATE INDEX IF NOT EXISTS idx_cb_proxy_uuid ON punishments(uuid, active)");
            safeExecute(connection, "CREATE INDEX IF NOT EXISTS idx_cb_proxy_ip ON punishments(ip, active)");

            try (Statement statement = connection.createStatement()) {
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS cb_lockdown (" +
                    "server VARCHAR(64) PRIMARY KEY," +
                    "reason TEXT," +
                    "enabled BOOLEAN NOT NULL DEFAULT FALSE," +
                    "by_uuid VARCHAR(36)," +
                    "at_time BIGINT" +
                    ")"
                );
            }

            try (Statement statement = connection.createStatement()) {
                statement.execute(
                    "CREATE TABLE IF NOT EXISTS cb_staff_mode (" +
                    "uuid VARCHAR(36) PRIMARY KEY," +
                    "name VARCHAR(16) NOT NULL," +
                    "data TEXT," +
                    "server VARCHAR(64)," +
                    "updated_at BIGINT NOT NULL" +
                    ")"
                );
            }
        }
    }

    public void recordPunishment(NetworkPayload payload) {
        if (dataSource == null || payload.getTypePunishment() == null) {
            return;
        }

        try (Connection connection = dataSource.getConnection()) {
            Integer localId = findLocalPunishmentId(connection, payload.getServer(), payload.getPunishmentId());
            if (localId == null) {
                insertPunishment(connection, payload);
            } else {
                updatePunishment(connection, localId, payload);
            }
        } catch (SQLException exception) {
            logger.error("Failed to persist punishment on proxy.", exception);
        }
    }

    public void deactivatePunishment(NetworkPayload payload) {
        if (dataSource == null) {
            return;
        }

        String sql =
            "UPDATE punishments SET active = FALSE, removed_by = ?, removed_at = ? " +
            "WHERE source_server = ? AND source_punishment_id = ?";

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, payload.getStaffUuid());
            statement.setLong(2, System.currentTimeMillis());
            statement.setString(3, payload.getServer());
            statement.setInt(4, payload.getPunishmentId() != null ? payload.getPunishmentId() : 0);
            statement.executeUpdate();
        } catch (SQLException exception) {
            logger.error("Failed to deactivate punishment on proxy.", exception);
        }
    }

    public Punishment getActiveBan(UUID uuid, String ip) {
        Punishment uuidBan = getLatestActiveBanByUuid(uuid);
        if (uuidBan != null) {
            return uuidBan;
        }
        return getLatestActiveBanByIp(ip);
    }

    public void saveStaffMode(UUID uuid, String name, String data, String server) {
        if (dataSource == null || uuid == null) {
            return;
        }

        String updateSql = "UPDATE cb_staff_mode SET name = ?, data = ?, server = ?, updated_at = ? WHERE uuid = ?";
        String insertSql = "INSERT INTO cb_staff_mode (uuid, name, data, server, updated_at) VALUES (?, ?, ?, ?, ?)";
        long now = System.currentTimeMillis();

        try (Connection connection = dataSource.getConnection();
             PreparedStatement update = connection.prepareStatement(updateSql)) {
            update.setString(1, name != null ? name : "Unknown");
            update.setString(2, data);
            update.setString(3, server);
            update.setLong(4, now);
            update.setString(5, uuid.toString());

            if (update.executeUpdate() == 0) {
                try (PreparedStatement insert = connection.prepareStatement(insertSql)) {
                    insert.setString(1, uuid.toString());
                    insert.setString(2, name != null ? name : "Unknown");
                    insert.setString(3, data);
                    insert.setString(4, server);
                    insert.setLong(5, now);
                    insert.executeUpdate();
                }
            }
        } catch (SQLException exception) {
            logger.error("Failed to persist staff mode state on proxy.", exception);
        }
    }

    public void clearStaffMode(UUID uuid) {
        if (dataSource == null || uuid == null) {
            return;
        }

        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("DELETE FROM cb_staff_mode WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            statement.executeUpdate();
        } catch (SQLException exception) {
            logger.error("Failed to clear staff mode state on proxy.", exception);
        }
    }

    public StaffModeRecord getStaffMode(UUID uuid) {
        if (dataSource == null || uuid == null) {
            return null;
        }

        String sql = "SELECT uuid, name, data, server, updated_at FROM cb_staff_mode WHERE uuid = ? LIMIT 1";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return new StaffModeRecord(
                        UUID.fromString(resultSet.getString("uuid")),
                        resultSet.getString("name"),
                        resultSet.getString("data"),
                        resultSet.getString("server"),
                        resultSet.getLong("updated_at")
                    );
                }
            }
        } catch (SQLException exception) {
            logger.error("Failed to query staff mode state on proxy.", exception);
        }

        return null;
    }

    public void disconnect() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }

    public String getActiveDatabaseType() {
        return activeDatabaseType;
    }

    private void connectWithType(String dbType) throws SQLException {
        HikariDataSource newDataSource = createDataSource(dbType);
        try (Connection ignored = newDataSource.getConnection()) {
            if (dataSource != null && !dataSource.isClosed()) {
                dataSource.close();
            }
            dataSource = newDataSource;
            activeDatabaseType = dbType;
            logger.info("Proxy database connected successfully using " + dbType + ".");
        } catch (SQLException exception) {
            newDataSource.close();
            throw exception;
        }
    }

    private HikariDataSource createDataSource(String dbType) {
        HikariConfig hikariConfig = new HikariConfig();
        String jdbcUrl;
        String driverClassName;
        String username = config.getUsername();
        String password = config.getPassword();

        switch (dbType) {
            case "mysql":
                driverClassName = "com.mysql.cj.jdbc.Driver";
                jdbcUrl = String.format(
                    "jdbc:mysql://%s:%d/%s?useSSL=false&allowPublicKeyRetrieval=true",
                    config.getHost(),
                    config.getPort(),
                    config.getName()
                );
                break;
            case "h2":
                driverClassName = "org.h2.Driver";
                jdbcUrl = "jdbc:h2:file:" + dataDirectory.resolve("database").toAbsolutePath();
                if (username == null || username.isBlank() || username.equalsIgnoreCase("root")) {
                    username = "sa";
                }
                if (password == null) {
                    password = "";
                }
                logger.warn("Proxy mode is using local H2 storage. MySQL is optional, not required.");
                break;
            default:
                throw new IllegalStateException(
                    "Unsupported proxy database type '" + dbType + "'. Supported types: h2, mysql."
                );
        }

        hikariConfig.setJdbcUrl(jdbcUrl);
        hikariConfig.setDriverClassName(driverClassName);
        hikariConfig.setUsername(username);
        hikariConfig.setPassword(password);
        hikariConfig.setMaximumPoolSize(5);
        hikariConfig.setMinimumIdle(1);
        hikariConfig.setConnectionTimeout(30000L);
        hikariConfig.setIdleTimeout(600000L);
        hikariConfig.setMaxLifetime(1800000L);
        hikariConfig.setPoolName("CraftersBan-Proxy-Pool");
        return new HikariDataSource(hikariConfig);
    }

    private void insertPunishment(Connection connection, NetworkPayload payload) throws SQLException {
        String sql =
            "INSERT INTO punishments (" +
            "uuid, name, ip, type, reason, staff_uuid, staff_name, duration, start_time, end_time, " +
            "active, silent, server, removed_by, removed_at, typeId, source_server, source_punishment_id" +
            ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindPunishment(statement, payload, null);
            statement.executeUpdate();
        }
    }

    private void updatePunishment(Connection connection, int localId, NetworkPayload payload) throws SQLException {
        String sql =
            "UPDATE punishments SET uuid = ?, name = ?, ip = ?, type = ?, reason = ?, staff_uuid = ?, staff_name = ?, " +
            "duration = ?, start_time = ?, end_time = ?, active = ?, silent = ?, server = ?, removed_by = ?, removed_at = ?, " +
            "typeId = ?, source_server = ?, source_punishment_id = ? WHERE id = ?";

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bindPunishment(statement, payload, localId);
            statement.executeUpdate();
        }
    }

    private void bindPunishment(PreparedStatement statement, NetworkPayload payload, Integer localId) throws SQLException {
        statement.setString(1, safeUuid(payload.getPlayerUuid()).toString());
        statement.setString(2, payload.getPlayerName() != null ? payload.getPlayerName() : "Unknown");
        statement.setString(3, payload.getPlayerIp());
        statement.setString(4, payload.getTypePunishment());
        statement.setString(5, payload.getReason() != null ? payload.getReason() : "No reason provided");
        statement.setString(6, safeUuid(payload.getStaffUuid()).toString());
        statement.setString(7, payload.getStaff() != null ? payload.getStaff() : "CONSOLE");
        statement.setLong(8, payload.getDuration() != null ? payload.getDuration() : -1L);
        statement.setLong(9, payload.getStart() != null ? payload.getStart() : System.currentTimeMillis());
        statement.setLong(10, payload.getEnd() != null ? payload.getEnd() : -1L);
        statement.setBoolean(11, payload.getActive() == null || payload.getActive());
        statement.setBoolean(12, payload.getSilent() != null && payload.getSilent());
        statement.setString(13, payload.getServer() != null ? payload.getServer() : "proxy");
        statement.setString(14, payload.getType() == dev.xunknown.craftersban.network.NetworkMessage.PUNISHMENT_REMOVED
            ? safeUuid(payload.getStaffUuid()).toString()
            : null);
        if (payload.getType() == dev.xunknown.craftersban.network.NetworkMessage.PUNISHMENT_REMOVED) {
            statement.setLong(15, System.currentTimeMillis());
        } else {
            statement.setObject(15, null);
        }
        // typeId is the sequential punishment number for this player (e.g. 1st ban, 2nd ban).
        // punishmentId is the DB primary key from the Spigot side — a different concept.
        // We prefer payload.getTypeId(); fall back to 0 if absent (older plugin versions).
        int resolvedTypeId = payload.getTypeId() != null ? payload.getTypeId() : 0;
        statement.setInt(16, resolvedTypeId);
        statement.setString(17, payload.getServer());
        statement.setInt(18, payload.getPunishmentId() != null ? payload.getPunishmentId() : 0);
        if (localId != null) {
            statement.setInt(19, localId);
        }
    }

    private Integer findLocalPunishmentId(Connection connection, String sourceServer, Integer sourcePunishmentId) throws SQLException {
        if (sourceServer == null || sourcePunishmentId == null) {
            return null;
        }

        String sql = "SELECT id FROM punishments WHERE source_server = ? AND source_punishment_id = ? LIMIT 1";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, sourceServer);
            statement.setInt(2, sourcePunishmentId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt("id");
                }
            }
        }
        return null;
    }

    private Punishment getLatestActiveBanByUuid(UUID uuid) {
        if (uuid == null) {
            return null;
        }

        String sql =
            "SELECT * FROM punishments WHERE uuid = ? AND type IN ('BAN', 'IP_BAN') AND active = TRUE " +
            "ORDER BY start_time DESC LIMIT 1";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, uuid.toString());
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return mapPunishment(resultSet);
                }
            }
        } catch (SQLException exception) {
            logger.error("Failed to query active UUID ban on proxy.", exception);
        }
        return null;
    }

    private Punishment getLatestActiveBanByIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return null;
        }

        String sql =
            "SELECT * FROM punishments WHERE ip = ? AND type = 'IP_BAN' AND active = TRUE " +
            "ORDER BY start_time DESC LIMIT 1";
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, ip);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return mapPunishment(resultSet);
                }
            }
        } catch (SQLException exception) {
            logger.error("Failed to query active IP ban on proxy.", exception);
        }
        return null;
    }

    private Punishment mapPunishment(ResultSet resultSet) throws SQLException {
        dev.xunknown.craftersban.core.models.PunishmentImpl punishment = new dev.xunknown.craftersban.core.models.PunishmentImpl();
        punishment.setId(resultSet.getInt("id"));
        punishment.setUuid(UUID.fromString(resultSet.getString("uuid")));
        punishment.setName(resultSet.getString("name"));
        punishment.setIp(resultSet.getString("ip"));
        punishment.setType(PunishmentType.valueOf(resultSet.getString("type")));
        punishment.setReason(resultSet.getString("reason"));
        punishment.setStaffUuid(UUID.fromString(resultSet.getString("staff_uuid")));
        punishment.setStaffName(resultSet.getString("staff_name"));
        punishment.setDuration(resultSet.getLong("duration"));
        punishment.setStart(resultSet.getLong("start_time"));
        punishment.setEnd(resultSet.getLong("end_time"));
        punishment.setActive(resultSet.getBoolean("active"));
        punishment.setSilent(resultSet.getBoolean("silent"));
        punishment.setServer(resultSet.getString("server"));
        return punishment;
    }

    private void safeExecute(Connection connection, String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException ignored) {
        }
    }

    private UUID safeUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return ZERO_UUID;
        }
        return UUID.fromString(raw);
    }

    public static final class StaffModeRecord {
        private final UUID uuid;
        private final String name;
        private final String data;
        private final String server;
        private final long updatedAt;

        public StaffModeRecord(UUID uuid, String name, String data, String server, long updatedAt) {
            this.uuid = uuid;
            this.name = name;
            this.data = data;
            this.server = server;
            this.updatedAt = updatedAt;
        }

        public UUID getUuid() {
            return uuid;
        }

        public String getName() {
            return name;
        }

        public String getData() {
            return data;
        }

        public String getServer() {
            return server;
        }

        public long getUpdatedAt() {
            return updatedAt;
        }
    }
}
