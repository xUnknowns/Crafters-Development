package dev.xunknown.crafterslogin.velocity;

import org.slf4j.Logger;

import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * PremiumManager — Manages premium user state and Mojang verification on Velocity via CraftersGate Rust store.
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

    public CompletableFuture<Boolean> isPremiumEnabled(String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (database == null || database.getBridge() == null) {
                return false;
            }
            return database.getBridge().getPremiumInfo(username)
                    .map(info -> info.enabled())
                    .orElse(false);
        });
    }

    public CompletableFuture<Boolean> enablePremium(String username) {
        return mojangAPI.getUUID(username).thenCompose(mojangUuidOpt -> {
            if (mojangUuidOpt.isEmpty()) {
                logger.info("[Premium] Rejected - {} is not a premium Mojang account", username);
                return CompletableFuture.completedFuture(false);
            }

            UUID mojangUuid = mojangUuidOpt.get();
            return setPremium(username, mojangUuid, true)
                    .thenApply(v -> {
                        logger.info("[Premium] Enabled for {} (Mojang UUID: {})", username, mojangUuid);
                        return true;
                    })
                    .exceptionally(e -> {
                        logger.error("Error enabling premium: {}", e.getMessage());
                        return false;
                    });
        });
    }

    public CompletableFuture<Boolean> disablePremium(String username) {
        return setPremium(username, null, false)
                .thenApply(v -> {
                    logger.info("[Premium] Disabled premium for {}", username);
                    return true;
                })
                .exceptionally(e -> {
                    logger.error("Error disabling premium for {}", username, e);
                    return false;
                });
    }

    public CompletableFuture<Optional<UUID>> getMojangUUID(String username) {
        return CompletableFuture.supplyAsync(() -> {
            if (database == null || database.getBridge() == null) {
                return Optional.empty();
            }
            return database.getBridge().getPremiumInfo(username)
                    .filter(info -> info.enabled() && info.mojangUuid() != null)
                    .map(info -> info.mojangUuid());
        });
    }

    public void createTable() {
        // Handled natively during CraftersGate Rust schema migration.
    }

    public CompletableFuture<Void> setPremium(String username, UUID mojangUuid, boolean enabled) {
        return CompletableFuture.runAsync(() -> {
            if (database == null || database.getBridge() == null) {
                return;
            }
            database.getBridge().setPremium(username, mojangUuid, enabled);
        });
    }
}
