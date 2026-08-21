package dev.xunknown.crafterslogin.velocity;

import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * PremiumManager - Manages premium user database and Mojang verification
 * Used by Velocity proxy to track which users want premium mode
 */
public class PremiumManager {
    private final VelocityDatabase database;
    private final MojangAPI mojangAPI;
    private final Logger logger;

    public PremiumManager(VelocityDatabase database, MojangAPI mojangAPI, Logger logger) {
        this.database = database;
        this.mojangAPI = mojangAPI;
        this.logger = logger;
    }

    /**
     * Check if a player has enabled premium mode in database
     */
    public CompletableFuture<Boolean> isPremiumEnabled(String username) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "SELECT enabled FROM premium_users WHERE username = ?";
            try (Connection conn = database.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(sql)) {
                stmt.setString(1, username.toLowerCase());
                var rs = stmt.executeQuery();
                if (rs.next()) {
                    return rs.getBoolean("enabled");
                }
            } catch (SQLException e) {
                logger.error("[Premium] Error checking premium status from DB: " + e.getMessage());
            }
            return false;
        });
    }

    /**
     * Enable premium mode for a user (called by /premium command)
     * Only works if the username is actually premium with Mojang
     */
    public CompletableFuture<Boolean> enablePremium(String username) {
        return mojangAPI.getUUID(username).thenCompose(mojangUuidOpt -> {
            if (mojangUuidOpt.isEmpty()) {
                logger.info("[Premium] Rejected - " + username + " is not a premium Mojang account");
                return CompletableFuture.completedFuture(false);
            }

            UUID mojangUuid = mojangUuidOpt.get();

            // Use setPremium which correctly saves to premium_users table
            return setPremium(username, mojangUuid, true)
                .thenApply(v -> {
                    logger.info("[Premium] Enabled for " + username + " (Mojang UUID: " + mojangUuid + ")");
                    return true;
                })
                .exceptionally(e -> {
                    logger.error("Error enabling premium: " + e.getMessage());
                    return false;
                });
        });
    }

    /**
     * Disable premium mode for a user (called by /premium disable)
     */
    public CompletableFuture<Boolean> disablePremium(String username) {
        return setPremium(username, null, false)
            .thenApply(v -> {
                logger.info("[Premium] Disabled premium for " + username);
                return true;
            })
            .exceptionally(e -> {
                logger.error("Error disabling premium for " + username, e);
                return false;
            });
    }

    /**
     * Get the Mojang UUID for a premium user
     */
    public CompletableFuture<Optional<UUID>> getMojangUUID(String username) {
        return CompletableFuture.supplyAsync(() -> {
            try (Connection conn = database.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                     "SELECT mojang_uuid FROM premium_users WHERE username = ? AND enabled = 1")) {
                stmt.setString(1, username.toLowerCase());

                try (var rs = stmt.executeQuery()) {
                    if (rs.next()) {
                        String uuidStr = rs.getString("mojang_uuid");
                        if (uuidStr != null && !uuidStr.isEmpty()) {
                            return Optional.of(UUID.fromString(uuidStr));
                        }
                    }
                }
                return Optional.empty();
            } catch (SQLException e) {
                logger.error("Error getting Mojang UUID: " + e.getMessage());
                return Optional.empty();
            }
        });
    }

    /**
     * Create account table if not exists
     */
    public void createTable() {
        try (Connection conn = database.getConnection();
             PreparedStatement stmt = conn.prepareStatement(
                 "CREATE TABLE IF NOT EXISTS premium_users (" +
                 "username TEXT PRIMARY KEY," +
                 "mojang_uuid TEXT," +
                 "enabled INTEGER DEFAULT 0," +
                 "updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP" +
                 ")")) {
            stmt.execute();

            // Create index
            try (PreparedStatement idx = conn.prepareStatement(
                "CREATE INDEX IF NOT EXISTS idx_premium ON premium_users(enabled)")) {
                idx.execute();
            }

            logger.info("[Premium] Database table ready");
        } catch (SQLException e) {
            logger.error("Error creating table: " + e.getMessage());
        }
    }

    public CompletableFuture<Void> setPremium(String username, UUID mojangUuid, boolean enabled) {
        return CompletableFuture.runAsync(() -> {
            try (Connection conn = database.getConnection();
                 PreparedStatement stmt = conn.prepareStatement(
                     "MERGE INTO premium_users (username, mojang_uuid, enabled, updated_at) KEY(username) VALUES (?, ?, ?, CURRENT_TIMESTAMP)")) {
                stmt.setString(1, username.toLowerCase());
                if (mojangUuid != null) {
                    stmt.setString(2, mojangUuid.toString());
                } else {
                    stmt.setNull(2, java.sql.Types.VARCHAR);
                }
                stmt.setInt(3, enabled ? 1 : 0);
                stmt.executeUpdate();
                logger.debug("[Premium] Saved to DB: " + username + " enabled=" + enabled);
            } catch (SQLException e) {
                logger.error("Error saving premium status: " + e.getMessage());
            }
        });
    }
}
