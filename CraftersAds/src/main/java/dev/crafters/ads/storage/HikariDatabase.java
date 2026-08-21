package dev.crafters.ads.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.model.Ad;
import dev.crafters.ads.model.AdStatus;
import dev.crafters.ads.model.Mute;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

public abstract class HikariDatabase implements AdRepository {

    protected final CraftersAds plugin;
    protected HikariDataSource dataSource;

    public HikariDatabase(CraftersAds plugin) {
        this.plugin = plugin;
    }

    protected abstract HikariConfig getHikariConfig();

    protected abstract String getCreateAdsTableQuery();

    protected abstract String getCreateMutesTableQuery();

    @Override
    public void initialize() {
        try {
            dataSource = new HikariDataSource(getHikariConfig());
            createTables();
        } catch (Exception e) {
            plugin.getLogger().log(Level.SEVERE, "Could not initialize database.", e);
        }
    }

    @Override
    public void close() {
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }

    private void createTables() throws SQLException {
        try (Connection conn = dataSource.getConnection();
             PreparedStatement stmt1 = conn.prepareStatement(getCreateAdsTableQuery());
             PreparedStatement stmt2 = conn.prepareStatement(getCreateMutesTableQuery())) {
            stmt1.execute();
            stmt2.execute();
        }
    }

    @Override
    public void saveAd(Ad ad) {
        String sql = "INSERT INTO ads (id, owner, message, tier, color, title, discord, created_at, expires_at, status) " +
                "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, ad.getId());
            pstmt.setString(2, ad.getOwner().toString());
            pstmt.setString(3, ad.getMessage());
            pstmt.setString(4, ad.getTier());
            pstmt.setString(5, ad.getColor() != null ? ad.getColor() : "");
            pstmt.setString(6, ad.getTitle() != null ? ad.getTitle() : "");
            pstmt.setBoolean(7, ad.isDiscord());
            pstmt.setLong(8, ad.getCreatedAt());
            pstmt.setLong(9, ad.getExpiresAt());
            pstmt.setString(10, ad.getStatus().name());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to save ad: " + ad.getId(), e);
        }
    }

    @Override
    public void updateAd(Ad ad) {
        String sql = "UPDATE ads SET status = ? WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, ad.getStatus().name());
            pstmt.setString(2, ad.getId());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to update ad: " + ad.getId(), e);
        }
    }

    @Override
    public Ad getAd(String id) {
        String sql = "SELECT * FROM ads WHERE id = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, id);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return mapRowToAd(rs);
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to fetch ad: " + id, e);
        }
        return null;
    }

    @Override
    public List<Ad> getActiveAds() {
        List<Ad> ads = new ArrayList<>();
        String sql = "SELECT * FROM ads WHERE status = 'ACTIVE' OR status = 'QUEUED'";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            while (rs.next()) {
                ads.add(mapRowToAd(rs));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to fetch active ads", e);
        }
        return ads;
    }

    @Override
    public List<Ad> getAllAds() {
        List<Ad> ads = new ArrayList<>();
        String sql = "SELECT * FROM ads ORDER BY created_at DESC";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            while (rs.next()) {
                ads.add(mapRowToAd(rs));
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to fetch all ads", e);
        }
        return ads;
    }

    @Override
    public void cancelAllAds() {
        String sql = "UPDATE ads SET status = 'CANCELLED' WHERE status = 'ACTIVE' OR status = 'QUEUED'";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to cancel all ads", e);
        }
    }

    @Override
    public List<Ad> getAdsByOwner(UUID owner, int page, int pageSize) {
        List<Ad> ads = new ArrayList<>();
        int offset = (page - 1) * pageSize;
        String sql = "SELECT * FROM ads WHERE owner = ? ORDER BY created_at DESC LIMIT ? OFFSET ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, owner.toString());
            pstmt.setInt(2, pageSize);
            pstmt.setInt(3, offset);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    ads.add(mapRowToAd(rs));
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to fetch ads for owner: " + owner, e);
        }
        return ads;
    }

    @Override
    public int getTotalAdsByOwner(UUID owner) {
        String sql = "SELECT COUNT(*) FROM ads WHERE owner = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, owner.toString());
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to count ads for owner: " + owner, e);
        }
        return 0;
    }

    @Override
    public void mutePlayer(UUID uuid, long expiresAt, String reason) {
        String sql = "REPLACE INTO mutes (uuid, expires_at, reason) VALUES (?, ?, ?)";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.setLong(2, expiresAt);
            pstmt.setString(3, reason);
            pstmt.executeUpdate();
        } catch (SQLException e) {
            // H2/SQLite vs MySQL syntax for REPLACE/UPSERT, let's just use delete then insert
            try {
                unmutePlayer(uuid);
                String insert = "INSERT INTO mutes (uuid, expires_at, reason) VALUES (?, ?, ?)";
                try (Connection conn2 = dataSource.getConnection();
                     PreparedStatement pstmt2 = conn2.prepareStatement(insert)) {
                    pstmt2.setString(1, uuid.toString());
                    pstmt2.setLong(2, expiresAt);
                    pstmt2.setString(3, reason);
                    pstmt2.executeUpdate();
                }
            } catch (SQLException ex) {
                plugin.getLogger().log(Level.SEVERE, "Failed to mute player: " + uuid, ex);
            }
        }
    }

    @Override
    public void unmutePlayer(UUID uuid) {
        String sql = "DELETE FROM mutes WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            pstmt.executeUpdate();
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to unmute player: " + uuid, e);
        }
    }

    @Override
    public Mute getMute(UUID uuid) {
        String sql = "SELECT * FROM mutes WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, uuid.toString());
            try (ResultSet rs = pstmt.executeQuery()) {
                if (rs.next()) {
                    return new Mute(
                            UUID.fromString(rs.getString("uuid")),
                            rs.getLong("expires_at"),
                            rs.getString("reason")
                    );
                }
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Failed to fetch mute for: " + uuid, e);
        }
        return null;
    }

    private Ad mapRowToAd(ResultSet rs) throws SQLException {
        return new Ad(
                rs.getString("id"),
                UUID.fromString(rs.getString("owner")),
                rs.getString("message"),
                rs.getString("tier"),
                rs.getString("color").isEmpty() ? null : rs.getString("color"),
                rs.getString("title").isEmpty() ? null : rs.getString("title"),
                rs.getBoolean("discord"),
                rs.getLong("created_at"),
                rs.getLong("expires_at"),
                AdStatus.valueOf(rs.getString("status"))
        );
    }
}
