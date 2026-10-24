package dev.xunknown.craftersban.core.repository;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;

import java.io.IOException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Decorator pattern. Wraps the SQL repository and adds a blazing-fast
 * Caffeine Cache layer to ensure AsyncPlayerPreLoginEvent has 0 lag.
 */
public class CachedPunishmentRepository implements PunishmentRepository {

    private final PunishmentRepository sqlRepo;

    // We use Optional<Punishment> to also cache "NOT BANNED" results (Negative Caching).
    // This prevents database spam during bot attacks.
    private final Cache<String, Optional<Punishment>> activePunishmentsCache;
    private final Cache<UUID, List<String>> knownIpsCache;

    public CachedPunishmentRepository(PunishmentRepository sqlRepo) {
        this.sqlRepo = sqlRepo;
        
        // Cache configuration
        this.activePunishmentsCache = Caffeine.newBuilder()
                .expireAfterWrite(5, TimeUnit.MINUTES)
                .maximumSize(10000)
                .build();
                
        this.knownIpsCache = Caffeine.newBuilder()
                .expireAfterWrite(10, TimeUnit.MINUTES)
                .maximumSize(5000)
                .build();
    }

    @Override
    public void init() throws Exception {
        sqlRepo.init();
    }

    @Override
    public void close() throws IOException {
        activePunishmentsCache.invalidateAll();
        knownIpsCache.invalidateAll();
        sqlRepo.close();
    }

    private String getCacheKey(Object target, PunishmentType type) {
        return target.toString() + ":" + type.name();
    }

    @Override
    public Punishment getActivePunishment(UUID uuid, PunishmentType type) {
        String key = getCacheKey(uuid, type);
        
        Optional<Punishment> cached = activePunishmentsCache.getIfPresent(key);
        if (cached != null) {
            return cached.orElse(null); // Fast path (RAM)
        }

        // Slow path (SQL)
        Punishment p = sqlRepo.getActivePunishment(uuid, type);
        activePunishmentsCache.put(key, Optional.ofNullable(p));
        return p;
    }

    @Override
    public Punishment getActivePunishmentByIp(String ip, PunishmentType type) {
        String key = getCacheKey(ip, type);
        
        Optional<Punishment> cached = activePunishmentsCache.getIfPresent(key);
        if (cached != null) {
            return cached.orElse(null); // Fast path (RAM)
        }

        // Slow path (SQL)
        Punishment p = sqlRepo.getActivePunishmentByIp(ip, type);
        activePunishmentsCache.put(key, Optional.ofNullable(p));
        return p;
    }

    @Override
    public int insert(Punishment punishment) throws Exception {
        int id = sqlRepo.insert(punishment);
        
        // Invalidate cache so the next lookup pulls the new ban
        if (punishment.getUuid() != null) {
            activePunishmentsCache.invalidate(getCacheKey(punishment.getUuid(), punishment.getType()));
        }
        if (punishment.getIp() != null) {
            activePunishmentsCache.invalidate(getCacheKey(punishment.getIp(), punishment.getType()));
        }
        
        return id;
    }

    @Override
    public void deactivate(int punishmentId, UUID removedBy, String removedByName) throws Exception {
        Punishment p = sqlRepo.getPunishmentById(punishmentId);
        sqlRepo.deactivate(punishmentId, removedBy, removedByName);
        
        if (p != null) {
            if (p.getUuid() != null) {
                activePunishmentsCache.invalidate(getCacheKey(p.getUuid(), p.getType()));
            }
            if (p.getIp() != null) {
                activePunishmentsCache.invalidate(getCacheKey(p.getIp(), p.getType()));
            }
        } else {
            // Fallback just in case
            activePunishmentsCache.invalidateAll();
        }
    }

    @Override
    public void upsertPlayerIp(UUID uuid, String name, String ip) {
        // Execute async or sync depending on implementation preference.
        // For safety, pass to SQL directly.
        sqlRepo.upsertPlayerIp(uuid, name, ip);
        knownIpsCache.invalidate(uuid);
    }

    @Override
    public List<String> getKnownIps(UUID uuid) {
        List<String> cached = knownIpsCache.getIfPresent(uuid);
        if (cached != null) {
            return cached;
        }
        
        List<String> ips = sqlRepo.getKnownIps(uuid);
        knownIpsCache.put(uuid, ips);
        return ips;
    }
    
    /**
     * Called by the Redis PubSub listener when another server issues a punishment.
     * Keeps this server's cache perfectly in sync.
     */
    public void invalidateLocalCache(String target, PunishmentType type) {
        activePunishmentsCache.invalidate(target + ":" + type.name());
    }

    @Override
    public dev.xunknown.craftersban.api.models.PlayerData getPlayerData(String name) { return sqlRepo.getPlayerData(name); }

    @Override
    public dev.xunknown.craftersban.api.models.PlayerData getPlayerDataByUuid(java.util.UUID uuid) { return sqlRepo.getPlayerDataByUuid(uuid); }

    @Override
    public List<Punishment> getPlayerHistory(java.util.UUID uuid, int page, int pageSize) { return sqlRepo.getPlayerHistory(uuid, page, pageSize); }

    @Override
    public int countPlayerHistory(java.util.UUID uuid) { return sqlRepo.countPlayerHistory(uuid); }

    @Override
    public int countActivePunishments(PunishmentType type) { return sqlRepo.countActivePunishments(type); }

    @Override
    public List<Punishment> getActivePunishments(PunishmentType type, int page, int pageSize) { return sqlRepo.getActivePunishments(type, page, pageSize); }

    @Override
    public Punishment getPunishmentById(int id) { return sqlRepo.getPunishmentById(id); }

    @Override
    public Punishment getMostRecentActiveWarn(java.util.UUID uuid) { return sqlRepo.getMostRecentActiveWarn(uuid); }

    @Override
    public String getLastKnownIp(java.util.UUID uuid) { return sqlRepo.getLastKnownIp(uuid); }

    @Override
    public List<Punishment> getPlayerPunishments(java.util.UUID uuid, PunishmentType type, int page, int pageSize) { return sqlRepo.getPlayerPunishments(uuid, type, page, pageSize); }

    @Override
    public int countPlayerPunishments(java.util.UUID uuid, PunishmentType type) { return sqlRepo.countPlayerPunishments(uuid, type); }

    @Override
    public int getNextTypeId(PunishmentType type, boolean permanent) { return sqlRepo.getNextTypeId(type, permanent); }

    @Override
    public int countTotalPunishments() { return sqlRepo.countTotalPunishments(); }

    @Override
    public int countTotalPermanentBans() { return sqlRepo.countTotalPermanentBans(); }

    @Override
    public int countTotalTemporaryBans() { return sqlRepo.countTotalTemporaryBans(); }

    @Override
    public int countTotalIpBans() { return sqlRepo.countTotalIpBans(); }

    @Override
    public List<Punishment> getPunishmentsByStaff(java.util.UUID staffUuid, int limit) { return sqlRepo.getPunishmentsByStaff(staffUuid, limit); }

    @Override
    public List<Punishment> getRecentHistory(int page, int pageSize) { return sqlRepo.getRecentHistory(page, pageSize); }

    @Override
    public int getHistoryCount(java.util.UUID uuid) { return sqlRepo.getHistoryCount(uuid); }

    @Override
    public List<dev.xunknown.craftersban.api.models.PlayerData> getPlayersFromIp(String ip) { return sqlRepo.getPlayersFromIp(ip); }

    @Override
    public void expireActivePunishments() {
        // Delegate to SQL; also flush the Caffeine cache so stale entries don't survive
        sqlRepo.expireActivePunishments();
        activePunishmentsCache.invalidateAll();
    }

    @Override
    public void resetDatabase() throws Exception {
        sqlRepo.resetDatabase();
        activePunishmentsCache.invalidateAll();
        knownIpsCache.invalidateAll();
    }
}
