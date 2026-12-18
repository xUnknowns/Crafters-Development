package dev.xunknown.craftersban.gate;

import com.craftersgate.api.wire.GateDecision;
import dev.xunknown.craftersban.api.PunishmentRepository;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.config.ConfigManager;
import dev.xunknown.craftersban.core.models.PunishmentImpl;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

/**
 * {@link PunishmentRepository} backed 100% by CraftersGate's Rust SQLite/MySQL store and
 * in-memory negative cache. Replaces {@code SqlPunishmentRepository},
 * {@code CachedPunishmentRepository}, HikariCP, H2, MySQL Connector, Caffeine, and Jedis.
 */
public final class RustPunishmentRepository implements PunishmentRepository {

    private final BanGate gate;
    private final ConfigManager config;
    private final Path dataDirectory;

    public RustPunishmentRepository(BanGate gate, ConfigManager config, Path dataDirectory) {
        this.gate = gate;
        this.config = config;
        this.dataDirectory = dataDirectory;
    }

    @Override
    public void init() throws Exception {
        GateDecision decision = gate.configureStore(config, dataDirectory);
        if (!decision.allowed()) {
            throw new IOException("Rust store initialization failed: "
                    + BanEnvelopes.extractFailureDetail(decision, decision.reason()));
        }
    }

    @Override
    public void close() {
        // Pool lifecycle is managed inside CraftersGate's native core.
    }

    @Override
    public int deleteAllHistory() throws Exception {
        GateDecision decision = gate.send(BanEnvelopes.punishDeleteAllHistory());
        if (!decision.allowed()) {
            throw new IOException(BanEnvelopes.extractFailureDetail(decision, "Failed to delete history"));
        }
        return (int) Math.max(0L, BanEnvelopes.extractAckId(decision, 0L));
    }

    @Override
    public int deletePlayerHistory(UUID uuid) throws Exception {
        if (uuid == null) {
            return 0;
        }
        GateDecision decision = gate.send(BanEnvelopes.punishDeletePlayerHistory(uuid));
        if (!decision.allowed()) {
            throw new IOException(BanEnvelopes.extractFailureDetail(decision, "Failed to delete player history"));
        }
        return (int) Math.max(0L, BanEnvelopes.extractAckId(decision, 0L));
    }

    @Override
    public boolean deleteSanctionById(int sanctionId) throws Exception {
        if (sanctionId <= 0) {
            return false;
        }
        GateDecision decision = gate.send(BanEnvelopes.punishDeleteSanctionById(sanctionId));
        if (!decision.allowed()) {
            throw new IOException(BanEnvelopes.extractFailureDetail(decision, "Failed to delete sanction"));
        }
        return BanEnvelopes.extractAckId(decision, 0L) > 0L;
    }

    @Override
    public void resetDatabase() throws Exception {
        GateDecision decision = gate.send(BanEnvelopes.dbReset());
        if (!decision.allowed()) {
            throw new IOException(BanEnvelopes.extractFailureDetail(decision, "Database reset failed"));
        }
    }

    @Override
    public void expireActivePunishments() {
        gate.send(BanEnvelopes.punishExpireScan(System.currentTimeMillis()));
    }

    @Override
    public Punishment getActivePunishment(UUID uuid, PunishmentType type) {
        if (uuid == null || type == null) {
            return null;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishGetActive(uuid, type, "", System.currentTimeMillis()));
        return BanEnvelopes.extractFirstPunishment(decision).orElse(null);
    }

    @Override
    public Punishment getActivePunishmentByIp(String ip, PunishmentType type) {
        if (ip == null || ip.isBlank() || type == null) {
            return null;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishGetActive(BanEnvelopes.ZERO_UUID, type, ip, System.currentTimeMillis()));
        return BanEnvelopes.extractFirstPunishment(decision).orElse(null);
    }

    @Override
    public int insert(Punishment punishment) throws Exception {
        GateDecision decision = gate.send(BanEnvelopes.punishApply(punishment));
        if (!decision.allowed()) {
            throw new IOException(BanEnvelopes.extractFailureDetail(decision, "Failed to insert punishment"));
        }
        Punishment stored = BanEnvelopes.extractFirstPunishment(decision).orElse(null);
        if (stored != null) {
            if (punishment instanceof PunishmentImpl impl) {
                impl.setId(stored.getId());
                impl.setTypeId(stored.getTypeId());
            }
            return stored.getId();
        }
        return (int) BanEnvelopes.extractAckId(decision, -1L);
    }

    @Override
    public void deactivate(int punishmentId, UUID removedBy, String removedByName) throws Exception {
        deactivateWithCounter(punishmentId, removedBy, removedByName);
    }

    @Override
    public int deactivateWithCounter(int punishmentId, UUID removedBy, String removedByName) throws Exception {
        GateDecision decision = gate.send(
                BanEnvelopes.punishDeactivate(punishmentId, removedBy, removedByName, System.currentTimeMillis()));
        if (!decision.allowed()) {
            throw new IOException(BanEnvelopes.extractFailureDetail(decision, "Failed to deactivate punishment"));
        }
        long revId = BanEnvelopes.extractAckSecondary(decision, 0L);
        return revId > 0 ? (int) revId : punishmentId;
    }

    @Override
    public void upsertPlayerIp(UUID uuid, String name, String ip) {
        if (uuid == null || ip == null || ip.isBlank()) {
            return;
        }
        gate.send(BanEnvelopes.playerIpUpsert(uuid, name, ip, System.currentTimeMillis()));
    }

    @Override
    public List<String> getKnownIps(UUID uuid) {
        if (uuid == null) {
            return List.of();
        }
        GateDecision decision = gate.send(BanEnvelopes.playerKnownIps(uuid));
        return BanEnvelopes.extractPlayers(decision).stream()
                .map(PlayerData::getIp)
                .filter(ip -> ip != null && !ip.isEmpty())
                .toList();
    }

    @Override
    public PlayerData getPlayerData(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        GateDecision decision = gate.send(BanEnvelopes.playerGetData(BanEnvelopes.ZERO_UUID, name));
        return BanEnvelopes.extractFirstPlayer(decision).orElse(null);
    }

    @Override
    public PlayerData getPlayerDataByUuid(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        GateDecision decision = gate.send(BanEnvelopes.playerGetData(uuid, ""));
        return BanEnvelopes.extractFirstPlayer(decision).orElse(null);
    }

    @Override
    public List<Punishment> getPlayerHistory(UUID uuid, int page, int pageSize) {
        if (uuid == null) {
            return List.of();
        }
        int zeroBasedPage = Math.max(0, page - 1);
        GateDecision decision = gate.send(BanEnvelopes.punishHistory(uuid, null, zeroBasedPage, pageSize));
        return BanEnvelopes.extractPunishments(decision);
    }

    @Override
    public int countPlayerHistory(UUID uuid) {
        if (uuid == null) {
            return 0;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishCounts(uuid, null, System.currentTimeMillis()));
        return BanEnvelopes.extractCounts(decision)
                .map(BanEnvelopes.BanCounts::playerHistoryTotal)
                .orElse(0);
    }

    @Override
    public int countActivePunishments(PunishmentType type) {
        if (type == null) {
            return 0;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishCounts(BanEnvelopes.ZERO_UUID, type, System.currentTimeMillis()));
        return BanEnvelopes.extractCounts(decision)
                .map(BanEnvelopes.BanCounts::activeOfType)
                .orElse(0);
    }

    @Override
    public List<Punishment> getActivePunishments(PunishmentType type, int page, int pageSize) {
        if (type == null) {
            return List.of();
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishActiveList(type, page, pageSize, System.currentTimeMillis()));
        return BanEnvelopes.extractPunishments(decision);
    }

    @Override
    public Punishment getPunishmentById(int id) {
        GateDecision decision = gate.send(BanEnvelopes.punishGetById(id));
        return BanEnvelopes.extractFirstPunishment(decision).orElse(null);
    }

    @Override
    public Punishment getMostRecentActiveWarn(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishMostRecentWarn(uuid, System.currentTimeMillis()));
        return BanEnvelopes.extractFirstPunishment(decision).orElse(null);
    }

    @Override
    public String getLastKnownIp(UUID uuid) {
        List<String> ips = getKnownIps(uuid);
        return ips.isEmpty() ? null : ips.get(0);
    }

    @Override
    public List<Punishment> getPlayerPunishments(UUID uuid, PunishmentType type, int page, int pageSize) {
        if (uuid == null || type == null) {
            return List.of();
        }
        int zeroBasedPage = Math.max(0, page - 1);
        GateDecision decision = gate.send(BanEnvelopes.punishHistory(uuid, type, zeroBasedPage, pageSize));
        return BanEnvelopes.extractPunishments(decision);
    }

    @Override
    public int countPlayerPunishments(UUID uuid, PunishmentType type) {
        if (uuid == null || type == null) {
            return 0;
        }
        GateDecision decision = gate.send(
                BanEnvelopes.punishCounts(uuid, type, System.currentTimeMillis()));
        return BanEnvelopes.extractCounts(decision)
                .map(BanEnvelopes.BanCounts::playerOfTypeTotal)
                .orElse(0);
    }

    @Override
    public int getNextTypeId(PunishmentType type, boolean permanent) {
        if (type == null) {
            return 1;
        }
        GateDecision decision = gate.send(BanEnvelopes.punishNextTypeId(type, permanent));
        return (int) Math.max(1L, BanEnvelopes.extractAckId(decision, 1L));
    }

    @Override
    public int countTotalPunishments() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::total).orElse(0);
    }

    @Override
    public int countTotalPermanentBans() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::permBans).orElse(0);
    }

    @Override
    public int countTotalTemporaryBans() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::tempBans).orElse(0);
    }

    @Override
    public int countTotalIpBans() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::ipBans).orElse(0);
    }

    @Override
    public int countTotalBans() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision)
                .map(s -> s.permBans() + s.tempBans() + s.ipBans())
                .orElse(0);
    }

    @Override
    public int countTotalActiveBans() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::activeBans).orElse(0);
    }

    @Override
    public int countTotalMutes() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::totalMutes).orElse(0);
    }

    @Override
    public int countTotalWarns() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::totalWarns).orElse(0);
    }

    @Override
    public int countTotalKicks() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::totalKicks).orElse(0);
    }

    @Override
    public int countTotalUnbans() {
        GateDecision decision = gate.send(BanEnvelopes.punishStats(null));
        return BanEnvelopes.extractStats(decision).map(BanEnvelopes.BanStats::totalUnbans).orElse(0);
    }

    @Override
    public List<Punishment> getPunishmentsByStaff(UUID staffUuid, int limit) {
        GateDecision decision = gate.send(BanEnvelopes.punishByStaff(staffUuid, limit, 0L));
        return BanEnvelopes.extractPunishments(decision);
    }

    @Override
    public List<Punishment> getRecentHistory(int page, int pageSize) {
        GateDecision decision = gate.send(BanEnvelopes.punishRecentHistory(page, pageSize));
        return BanEnvelopes.extractPunishments(decision);
    }

    @Override
    public int getHistoryCount(UUID uuid) {
        return countPlayerHistory(uuid);
    }

    @Override
    public List<PlayerData> getPlayersFromIp(String ip) {
        if (ip == null || ip.isBlank()) {
            return List.of();
        }
        GateDecision decision = gate.send(BanEnvelopes.playerAlts(ip));
        return BanEnvelopes.extractPlayers(decision);
    }

    /** Executes an atomic staff rollback inside Rust SQL + invalidates active cache. */
    public List<Punishment> rollbackByStaff(
            UUID staffUuid, long sinceMs, UUID removedBy, String removedByName) {
        GateDecision decision = gate.send(BanEnvelopes.punishDeactivateByStaff(
                staffUuid, sinceMs, removedBy, removedByName, System.currentTimeMillis()));
        return BanEnvelopes.extractPunishments(decision);
    }
}
