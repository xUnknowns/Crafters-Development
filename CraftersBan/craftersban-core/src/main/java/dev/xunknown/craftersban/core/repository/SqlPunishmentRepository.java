package dev.xunknown.craftersban.core.repository;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.core.models.PunishmentImpl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Raw JDBC DAO implementation for MySQL/MariaDB/H2.
 * Strictly executes SQL queries without any caching or plugin logic.
 */
public class SqlPunishmentRepository implements PunishmentRepository {

    private HikariDataSource dataSource;
    private final String dbType;
    private final String host;
    private final int port;
    private final String dbName;
    private final String user;
    private final String password;

    public SqlPunishmentRepository(String dbType, String host, int port, String dbName, String user, String password) {
        this.dbType = dbType;
        this.host = host;
        this.port = port;
        this.dbName = dbName;
        this.user = user;
        this.password = password;
    }

    @Override
    public void init() throws Exception {
        HikariConfig config = new HikariConfig();
        String jdbcUrl;
        String driverClass;

        if ("mysql".equalsIgnoreCase(dbType) || "mariadb".equalsIgnoreCase(dbType)) {
            driverClass = "com.mysql.cj.jdbc.Driver";
            jdbcUrl = String.format("jdbc:mysql://%s:%d/%s?useSSL=false&allowPublicKeyRetrieval=true", host, port, dbName);
        } else if ("h2".equalsIgnoreCase(dbType) || "sqlite".equalsIgnoreCase(dbType)) {
            driverClass = "org.h2.Driver";
            jdbcUrl = "jdbc:h2:file:./plugins/CraftersBan/database;MODE=MySQL";
        } else {
            throw new IllegalArgumentException("Unsupported database type: " + dbType);
        }

        config.setJdbcUrl(jdbcUrl);
        config.setDriverClassName(driverClass);
        config.setUsername(user);
        config.setPassword(password);
        config.setMaximumPoolSize(10);
        config.setPoolName("CraftersBan-CorePool");

        this.dataSource = new HikariDataSource(config);

        // Initialize tables
        createTables();
    }

    private void createTables() throws Exception {
        String createPunishments = "CREATE TABLE IF NOT EXISTS craftersban_punishments (" +
                "id INT AUTO_INCREMENT PRIMARY KEY, " +
                "type_id INT, " +
                "uuid VARCHAR(36), " +
                "name VARCHAR(16), " +
                "ip VARCHAR(45), " +
                "type VARCHAR(16), " +
                "reason TEXT, " +
                "staff_uuid VARCHAR(36), " +
                "staff_name VARCHAR(16), " +
                "server VARCHAR(32), " +
                "duration BIGINT, " +
                "start_time BIGINT, " +
                "end_time BIGINT, " +
                "active BOOLEAN, " +
                "silent BOOLEAN, " +
                "removed_by VARCHAR(36), " +
                "removed_at BIGINT" +
                ")";

        String createPlayerIps = "CREATE TABLE IF NOT EXISTS craftersban_player_ips (" +
                "uuid VARCHAR(36), " +
                "name VARCHAR(16), " +
                "ip VARCHAR(45), " +
                "last_seen BIGINT, " +
                "PRIMARY KEY (uuid, ip)" +
                ")";

        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps1 = conn.prepareStatement(createPunishments);
             PreparedStatement ps2 = conn.prepareStatement(createPlayerIps)) {
            ps1.execute();
            ps2.execute();
        }
    }

    @Override
    public void close() throws IOException {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }

    @Override
    public Punishment getActivePunishment(UUID uuid, PunishmentType type) {
        String sql = "SELECT * FROM craftersban_punishments WHERE uuid = ? AND type = ? AND active = ? AND (end_time = -1 OR end_time > ?) ORDER BY id DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, type.name());
            ps.setBoolean(3, true);
            ps.setLong(4, System.currentTimeMillis());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToPunishment(rs);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @Override
    public Punishment getActivePunishmentByIp(String ip, PunishmentType type) {
        String sql = "SELECT * FROM craftersban_punishments WHERE ip = ? AND type = ? AND active = ? AND (end_time = -1 OR end_time > ?) ORDER BY id DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ip);
            ps.setString(2, type.name());
            ps.setBoolean(3, true);
            ps.setLong(4, System.currentTimeMillis());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return mapResultSetToPunishment(rs);
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @Override
    public int insert(Punishment p) throws Exception {
        String sql = "INSERT INTO craftersban_punishments (type_id, uuid, name, ip, type, reason, staff_uuid, staff_name, server, duration, start_time, end_time, active, silent) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            
            ps.setInt(1, p.getTypeId());
            ps.setString(2, p.getUuid() != null ? p.getUuid().toString() : null);
            ps.setString(3, p.getName());
            ps.setString(4, p.getIp());
            ps.setString(5, p.getType().name());
            ps.setString(6, p.getReason());
            ps.setString(7, p.getStaffUuid() != null ? p.getStaffUuid().toString() : null);
            ps.setString(8, p.getStaffName());
            ps.setString(9, p.getServer());
            ps.setLong(10, p.getDuration());
            ps.setLong(11, p.getStart());
            ps.setLong(12, p.getEnd());
            ps.setBoolean(13, p.isActive());
            ps.setBoolean(14, p.isSilent());

            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        }
        return -1;
    }

    @Override
    public void deactivate(int punishmentId, UUID removedBy, String removedByName) throws Exception {
        String sql = "UPDATE craftersban_punishments SET active = ?, removed_by = ?, removed_at = ? WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setBoolean(1, false);
            ps.setString(2, removedBy != null ? removedBy.toString() : null);
            ps.setLong(3, System.currentTimeMillis());
            ps.setInt(4, punishmentId);
            ps.executeUpdate();
        }
    }

    @Override
    public void upsertPlayerIp(UUID uuid, String name, String ip) {
        // H2 and MySQL UPSERT logic varies, but for simplicity here we use REPLACE or a standard merge.
        // Assuming MySQL/H2 compatibility mode:
        String sql = "MERGE INTO craftersban_player_ips (uuid, name, ip, last_seen) KEY (uuid, ip) VALUES (?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, name);
            ps.setString(3, ip);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (Exception e) {
            // Fallback for strict MySQL without MERGE
            try {
                String fallbackSql = "INSERT INTO craftersban_player_ips (uuid, name, ip, last_seen) VALUES (?, ?, ?, ?) ON DUPLICATE KEY UPDATE name=?, last_seen=?";
                try (Connection conn2 = dataSource.getConnection();
                     PreparedStatement ps2 = conn2.prepareStatement(fallbackSql)) {
                    ps2.setString(1, uuid.toString());
                    ps2.setString(2, name);
                    ps2.setString(3, ip);
                    ps2.setLong(4, System.currentTimeMillis());
                    ps2.setString(5, name);
                    ps2.setLong(6, System.currentTimeMillis());
                    ps2.executeUpdate();
                }
            } catch (Exception ex) {
                ex.printStackTrace();
            }
        }
    }

    @Override
    public List<String> getKnownIps(UUID uuid) {
        List<String> ips = new ArrayList<>();
        String sql = "SELECT ip FROM craftersban_player_ips WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ips.add(rs.getString("ip"));
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return ips;
    }

    private Punishment mapResultSetToPunishment(ResultSet rs) throws Exception {
        PunishmentImpl p = new PunishmentImpl();
        p.setId(rs.getInt("id"));
        p.setTypeId(rs.getInt("type_id"));
        
        String uuidStr = rs.getString("uuid");
        if (uuidStr != null) p.setUuid(UUID.fromString(uuidStr));
        
        p.setName(rs.getString("name"));
        p.setIp(rs.getString("ip"));
        p.setType(PunishmentType.valueOf(rs.getString("type")));
        p.setReason(rs.getString("reason"));
        
        String staffUuidStr = rs.getString("staff_uuid");
        if (staffUuidStr != null) p.setStaffUuid(UUID.fromString(staffUuidStr));
        
        p.setStaffName(rs.getString("staff_name"));
        p.setServer(rs.getString("server"));
        p.setDuration(rs.getLong("duration"));
        p.setStart(rs.getLong("start_time"));
        p.setEnd(rs.getLong("end_time"));
        p.setActive(rs.getBoolean("active"));
        p.setSilent(rs.getBoolean("silent"));
        
        String removedByStr = rs.getString("removed_by");
        if (removedByStr != null) p.setRemovedBy(UUID.fromString(removedByStr));
        
        p.setRemovedAt(rs.getLong("removed_at"));
        return p;
    }

    @Override
    public dev.xunknown.craftersban.api.models.PlayerData getPlayerData(String name) {
        String sql = "SELECT uuid, name, ip, last_seen FROM craftersban_player_ips WHERE LOWER(name) = LOWER(?) ORDER BY last_seen DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    String playerName = rs.getString("name");
                    String ip = rs.getString("ip");
                    long lastSeen = rs.getLong("last_seen");
                    return new dev.xunknown.craftersban.api.models.PlayerData(uuid, playerName, ip, lastSeen);
                }
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPlayerData failed for " + name + ": " + e.getMessage());
        }
        return null;
    }

    @Override
    public dev.xunknown.craftersban.api.models.PlayerData getPlayerDataByUuid(java.util.UUID uuid) {
        String sql = "SELECT uuid, name, ip, last_seen FROM craftersban_player_ips WHERE uuid = ? ORDER BY last_seen DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    String playerName = rs.getString("name");
                    String ip = rs.getString("ip");
                    long lastSeen = rs.getLong("last_seen");
                    return new dev.xunknown.craftersban.api.models.PlayerData(uuid, playerName, ip, lastSeen);
                }
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPlayerDataByUuid failed for " + uuid + ": " + e.getMessage());
        }
        return null;
    }

    @Override
    public List<Punishment> getPlayerHistory(java.util.UUID uuid, int page, int pageSize) {
        List<Punishment> list = new ArrayList<>();
        String sql = "SELECT * FROM craftersban_punishments WHERE uuid = ? ORDER BY id DESC LIMIT ? OFFSET ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setInt(2, pageSize);
            ps.setInt(3, page * pageSize);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapResultSetToPunishment(rs));
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPlayerHistory failed: " + e.getMessage());
        }
        return list;
    }

    @Override
    public int countPlayerHistory(java.util.UUID uuid) {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countPlayerHistory failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public int countActivePunishments(PunishmentType type) {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE type = ? AND active = TRUE AND (end_time = -1 OR end_time > ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type.name());
            ps.setLong(2, System.currentTimeMillis());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countActivePunishments failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public List<Punishment> getActivePunishments(PunishmentType type, int page, int pageSize) {
        List<Punishment> list = new ArrayList<>();
        String sql = "SELECT * FROM craftersban_punishments WHERE type = ? AND active = TRUE AND (end_time = -1 OR end_time > ?) ORDER BY id DESC LIMIT ? OFFSET ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type.name());
            ps.setLong(2, System.currentTimeMillis());
            ps.setInt(3, pageSize);
            ps.setInt(4, page * pageSize);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapResultSetToPunishment(rs));
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getActivePunishments failed: " + e.getMessage());
        }
        return list;
    }

    @Override
    public Punishment getPunishmentById(int id) {
        String sql = "SELECT * FROM craftersban_punishments WHERE id = ? LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapResultSetToPunishment(rs);
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPunishmentById failed: " + e.getMessage());
        }
        return null;
    }

    @Override
    public Punishment getMostRecentActiveWarn(java.util.UUID uuid) {
        String sql = "SELECT * FROM craftersban_punishments WHERE uuid = ? AND type = 'WARN' AND active = TRUE ORDER BY id DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return mapResultSetToPunishment(rs);
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getMostRecentActiveWarn failed: " + e.getMessage());
        }
        return null;
    }

    @Override
    public String getLastKnownIp(java.util.UUID uuid) {
        String sql = "SELECT ip FROM craftersban_player_ips WHERE uuid = ? ORDER BY last_seen DESC LIMIT 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("ip");
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getLastKnownIp failed for " + uuid + ": " + e.getMessage());
        }
        return null;
    }

    @Override
    public List<Punishment> getPlayerPunishments(java.util.UUID uuid, PunishmentType type, int page, int pageSize) {
        List<Punishment> list = new ArrayList<>();
        String sql = "SELECT * FROM craftersban_punishments WHERE uuid = ? AND type = ? ORDER BY id DESC LIMIT ? OFFSET ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, type.name());
            ps.setInt(3, pageSize);
            ps.setInt(4, page * pageSize);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapResultSetToPunishment(rs));
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPlayerPunishments failed: " + e.getMessage());
        }
        return list;
    }

    @Override
    public int countPlayerPunishments(java.util.UUID uuid, PunishmentType type) {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ? AND type = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            ps.setString(2, type.name());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countPlayerPunishments failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public int getNextTypeId(PunishmentType type, boolean permanent) {
        // Distinguish permanent vs temporary when calculating the next sequential ID
        String sql;
        if (type == PunishmentType.BAN || type == PunishmentType.IP_BAN || type == PunishmentType.MUTE || type == PunishmentType.IP_MUTE) {
            if (permanent) {
                sql = "SELECT COALESCE(MAX(type_id), 0) + 1 FROM craftersban_punishments WHERE type = ? AND duration = -1";
            } else {
                sql = "SELECT COALESCE(MAX(type_id), 0) + 1 FROM craftersban_punishments WHERE type = ? AND duration > 0";
            }
        } else {
            sql = "SELECT COALESCE(MAX(type_id), 0) + 1 FROM craftersban_punishments WHERE type = ?";
        }

        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, type.name());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getNextTypeId failed: " + e.getMessage());
        }
        return 1;
    }

    @Override
    public int countTotalPunishments() {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countTotalPunishments failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public int countTotalPermanentBans() {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'BAN' AND duration = -1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countTotalPermanentBans failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public int countTotalTemporaryBans() {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'BAN' AND duration > 0";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countTotalTemporaryBans failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public int countTotalIpBans() {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE type = 'IP_BAN'";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return rs.getInt(1);
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] countTotalIpBans failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public List<Punishment> getPunishmentsByStaff(java.util.UUID staffUuid, int limit) {
        List<Punishment> list = new ArrayList<>();
        String sql = "SELECT * FROM craftersban_punishments WHERE staff_uuid = ? ORDER BY id DESC LIMIT ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, staffUuid.toString());
            ps.setInt(2, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapResultSetToPunishment(rs));
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPunishmentsByStaff failed: " + e.getMessage());
        }
        return list;
    }

    @Override
    public List<Punishment> getRecentHistory(int page, int pageSize) {
        List<Punishment> list = new ArrayList<>();
        String sql = "SELECT * FROM craftersban_punishments ORDER BY id DESC LIMIT ? OFFSET ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, pageSize);
            ps.setInt(2, page * pageSize);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(mapResultSetToPunishment(rs));
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getRecentHistory failed: " + e.getMessage());
        }
        return list;
    }

    @Override
    public int getHistoryCount(java.util.UUID uuid) {
        String sql = "SELECT COUNT(*) FROM craftersban_punishments WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getInt(1);
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getHistoryCount failed: " + e.getMessage());
        }
        return 0;
    }

    @Override
    public List<dev.xunknown.craftersban.api.models.PlayerData> getPlayersFromIp(String ip) {
        List<dev.xunknown.craftersban.api.models.PlayerData> list = new ArrayList<>();
        String sql = "SELECT uuid, name, ip, last_seen FROM craftersban_player_ips WHERE ip = ? ORDER BY last_seen DESC";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ip);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    UUID uuid = UUID.fromString(rs.getString("uuid"));
                    String name = rs.getString("name");
                    String playerIp = rs.getString("ip");
                    long lastSeen = rs.getLong("last_seen");
                    list.add(new dev.xunknown.craftersban.api.models.PlayerData(uuid, name, playerIp, lastSeen));
                }
            }
        } catch (Exception e) {
            java.util.logging.Logger.getLogger("CraftersBan").warning("[SqlRepo] getPlayersFromIp failed: " + e.getMessage());
        }
        return list;
    }



    @Override
    public void expireActivePunishments() {
        // Bulk deactivate all punishments where end_time has passed
        String sql = "UPDATE craftersban_punishments SET active = FALSE WHERE active = TRUE AND end_time != -1 AND end_time < ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    @Override
    public void resetDatabase() throws Exception {
        try (Connection conn = dataSource.getConnection();
             java.sql.Statement statement = conn.createStatement()) {
            boolean autoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                statement.executeUpdate("DELETE FROM craftersban_punishments");
                statement.executeUpdate("DELETE FROM craftersban_player_ips");
                conn.commit();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            } finally {
                conn.setAutoCommit(autoCommit);
            }
        }
    }
}
