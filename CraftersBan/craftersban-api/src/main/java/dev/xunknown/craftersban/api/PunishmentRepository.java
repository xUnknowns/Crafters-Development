package dev.xunknown.craftersban.api;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.io.IOException;
import java.util.List;
import java.util.UUID;

/**
 * Pure data access abstraction for Punishments.
 * Implementations handles database querying, cache logic, etc.
 */
public interface PunishmentRepository {
    
    /**
     * Initializes the repository (e.g. connects to DB, creates tables).
     */
    void init() throws Exception;
    
    /**
     * Closes the repository and releases resources.
     */
    void close() throws IOException;

    /**
     * Deletes all punishment history across the database.
     *
     * @return Number of deleted sanction records.
     */
    default int deleteAllHistory() throws Exception {
        return 0;
    }

    /**
     * Deletes all punishment history for a specific player UUID.
     *
     * @return Number of deleted sanction records.
     */
    default int deletePlayerHistory(UUID uuid) throws Exception {
        return 0;
    }

    /**
     * Deletes a single punishment record by its unique sanction ID.
     *
     * @return {@code true} if a record matched and was deleted.
     */
    default boolean deleteSanctionById(int sanctionId) throws Exception {
        return false;
    }

    /**
     * Clears all tables in the database.
     */
    void resetDatabase() throws Exception;

    /**
     * Scans for expired active punishments and deactivates them in DB + cache.
     * Safe to call from an async scheduled task.
     */
    void expireActivePunishments();

    /**
     * Retrieves the active punishment of a specific type for a UUID.
     * Guaranteed to be extremely fast (cached if possible).
     */
    Punishment getActivePunishment(UUID uuid, PunishmentType type);

    /**
     * Retrieves the active punishment of a specific type for an IP address.
     */
    Punishment getActivePunishmentByIp(String ip, PunishmentType type);

    /**
     * Inserts a new punishment into the repository.
     * The implementation must handle cache invalidation and Pub/Sub sync.
     * 
     * @return The ID of the inserted punishment.
     */
    int insert(Punishment punishment) throws Exception;

    /**
     * Deactivates a punishment (e.g. via unban/unmute).
     * The implementation must handle cache invalidation and Pub/Sub sync.
     */
    void deactivate(int punishmentId, UUID removedBy, String removedByName) throws Exception;

    /**
     * Deactivates a punishment and returns the type-specific revocation ID (e.g. unban #1, unmute #1).
     */
    default int deactivateWithCounter(int punishmentId, UUID removedBy, String removedByName) throws Exception {
        deactivate(punishmentId, removedBy, removedByName);
        return punishmentId;
    }

    /**
     * Upserts an IP address to a UUID's known addresses.
     */
    void upsertPlayerIp(UUID uuid, String name, String ip);

    /**
     * Gets all known IP addresses for a given UUID.
     */
    List<String> getKnownIps(UUID uuid);
    
    /**
     * Returns the last-known data record for a player by name.
     * Returns null if the player has never joined.
     */
    PlayerData getPlayerData(String name);

    /**
     * Returns the last-known data record for a player by UUID.
     */
    PlayerData getPlayerDataByUuid(java.util.UUID uuid);

    /**
     * Retrieves a paginated punishment history for a given UUID.
     */
    List<Punishment> getPlayerHistory(UUID uuid, int page, int pageSize);

    /**
     * Counts total punishments in a player's history.
     */
    int countPlayerHistory(UUID uuid);

    /**
     * Counts active punishments of a given type.
     */
    int countActivePunishments(PunishmentType type);

    /**
     * Returns all active punishments of a given type (paginated).
     */
    List<Punishment> getActivePunishments(PunishmentType type, int page, int pageSize);

    /**
     * Retrieves a punishment by its unique ID.
     */
    Punishment getPunishmentById(int id);

    /**
     * Gets the most recent active warning for a UUID.
     */
    Punishment getMostRecentActiveWarn(UUID uuid);

    /**
     * Gets the last known IP for a UUID.
     */
    String getLastKnownIp(UUID uuid);

    /**
     * Retrieves paginated punishment history of a specific type for a UUID.
     */
    List<Punishment> getPlayerPunishments(UUID uuid, PunishmentType type, int page, int pageSize);

    /**
     * Counts punishments of a specific type for a UUID.
     */
    int countPlayerPunishments(UUID uuid, PunishmentType type);

    /**
     * Gets the next global sequential ID for a specific punishment type and duration scope.
     * Separates permanent and temporary bans/mutes into independent sequence counters.
     *
     * @param type The punishment type
     * @param permanent True if the punishment has no expiry (-1L), false otherwise
     * @return The next 1-based sequential ID
     */
    int getNextTypeId(PunishmentType type, boolean permanent);

    /**
     * Counts the total number of all punishments in the system globally.
     */
    int countTotalPunishments();

    /**
     * Counts the total number of permanent bans in the system globally.
     */
    int countTotalPermanentBans();

    /**
     * Counts the total number of temporary bans in the system globally.
     */
    int countTotalTemporaryBans();

    /**
     * Counts the total number of IP bans in the system globally.
     */
    int countTotalIpBans();

    /**
     * Counts all bans in the system globally (permanent, temporary, and IP bans).
     */
    default int countTotalBans() {
        return countTotalPermanentBans() + countTotalTemporaryBans() + countTotalIpBans();
    }

    /**
     * Counts currently active bans across BAN and IP_BAN entries.
     */
    default int countTotalActiveBans() {
        return countActivePunishments(PunishmentType.BAN) + countActivePunishments(PunishmentType.IP_BAN);
    }

    default int countTotalMutes() { return 0; }
    default int countTotalWarns() { return 0; }
    default int countTotalKicks() { return 0; }
    default int countTotalUnbans() { return 0; }

    /**
     * Deactivates all punishments for a UUID applied by a specific staff member
     * (used in rollback operations).
     */
    List<Punishment> getPunishmentsByStaff(UUID staffUuid, int limit);

    /**
     * Gets the most recent punishments across all players (admin log view).
     */
    List<Punishment> getRecentHistory(int page, int pageSize);

    /**
     * Counts total punishments in the recent history log.
     */
    int getHistoryCount(UUID uuid);
    /**
     * Gets a list of player data associated with an IP address
     * @param ip The IP to look up
     * @return List of players who have logged in with this IP
     */
    List<PlayerData> getPlayersFromIp(String ip);
}
