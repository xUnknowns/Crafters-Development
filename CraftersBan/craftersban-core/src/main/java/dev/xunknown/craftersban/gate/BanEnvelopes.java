package dev.xunknown.craftersban.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import dev.xunknown.craftersban.api.models.PlayerData;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.core.models.PunishmentImpl;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Wire envelope builders and effect decoders shared by Spigot and Proxy modules. */
public final class BanEnvelopes {

    public static final UUID ZERO_UUID = new UUID(0L, 0L);

    private BanEnvelopes() {
        throw new AssertionError("No instances.");
    }

    public record BanCounts(int activeOfType, int playerHistoryTotal, int playerOfTypeTotal) {
    }

    public record BanStats(
            int total,
            int permBans,
            int tempBans,
            int ipBans,
            int playerTotal,
            int playerPermBans,
            int playerTempBans,
            int playerIpBans,
            int playerWarns,
            int playerMutes,
            int playerKicks,
            int activeBans,
            int totalMutes,
            int totalWarns,
            int totalKicks,
            int totalUnbans) {
    }

    public record TrackResolution(
            int level,
            PunishmentType type,
            long durationMs,
            boolean permanent,
            String reason) {
    }

    public record ExternalFormData(
            String sender,
            String username,
            PunishmentType type,
            long durationMs,
            String reason,
            long timestampMs) {
    }

    public static UUID subjectOrZero(UUID uuid) {
        return uuid != null ? uuid : ZERO_UUID;
    }

    public static String nonNull(String value) {
        return value != null ? value : "";
    }

    public static int toWireType(PunishmentType type) {
        if (type == null) {
            return 0;
        }
        return switch (type) {
            case BAN -> GateWire.BanPunishmentType.BAN;
            case MUTE -> GateWire.BanPunishmentType.MUTE;
            case WARN -> GateWire.BanPunishmentType.WARN;
            case KICK -> GateWire.BanPunishmentType.KICK;
            case IP_BAN -> GateWire.BanPunishmentType.IP_BAN;
            case IP_MUTE -> GateWire.BanPunishmentType.IP_MUTE;
        };
    }

    public static PunishmentType fromWireType(int code) {
        return switch (code) {
            case GateWire.BanPunishmentType.BAN -> PunishmentType.BAN;
            case GateWire.BanPunishmentType.MUTE -> PunishmentType.MUTE;
            case GateWire.BanPunishmentType.WARN -> PunishmentType.WARN;
            case GateWire.BanPunishmentType.KICK -> PunishmentType.KICK;
            case GateWire.BanPunishmentType.IP_BAN -> PunishmentType.IP_BAN;
            case GateWire.BanPunishmentType.IP_MUTE -> PunishmentType.IP_MUTE;
            default -> PunishmentType.WARN;
        };
    }

    public static GateEnvelope config(String version, boolean telemetryEnabled) {
        return GateEnvelope.of(GateWire.BanEvent.CONFIG, ZERO_UUID)
                .with(GateArg.text(nonNull(version)))
                .with(GateArg.of(telemetryEnabled ? 1L : 0L));
    }

    public static GateEnvelope discordBotConfig(String configJson, String serverName) {
        List<String> chunks = splitUtf8Chunks(nonNull(configJson), 3000);
        GateEnvelope env = GateEnvelope.of(GateWire.BanEvent.DISCORD_BOT_CONFIG, ZERO_UUID)
                .with(GateArg.text(chunks.isEmpty() ? "" : chunks.get(0)))
                .with(GateArg.text(nonNull(serverName)));
        for (int i = 1; i < chunks.size(); i++) {
            env = env.with(GateArg.text(chunks.get(i)));
        }
        return env;
    }

    public static GateEnvelope discordBotPoll() {
        return GateEnvelope.of(GateWire.BanEvent.DISCORD_BOT_POLL, ZERO_UUID);
    }

    public static GateEnvelope discordBotShutdown() {
        return GateEnvelope.of(GateWire.BanEvent.DISCORD_BOT_SHUTDOWN, ZERO_UUID);
    }

    public static GateEnvelope discordBotStats(
            int onlinePlayers, int maxPlayers, int totalBans, int activeBans, int totalSanctions) {
        return GateEnvelope.of(GateWire.BanEvent.DISCORD_BOT_STATS, ZERO_UUID)
                .with(GateArg.of(onlinePlayers))
                .with(GateArg.of(maxPlayers))
                .with(GateArg.of(totalBans))
                .with(GateArg.of(activeBans))
                .with(GateArg.of(totalSanctions));
    }

    public static GateEnvelope discordBotPlayerSeen(
            UUID uuid, String playerName, boolean online, boolean protectedPlayer) {
        return GateEnvelope.of(GateWire.BanEvent.DISCORD_BOT_PLAYER_SEEN, subjectOrZero(uuid))
                .with(GateArg.text(nonNull(playerName)))
                .with(GateArg.of(online ? 1L : 0L))
                .with(GateArg.of(protectedPlayer ? 1L : 0L));
    }

    /** Consolidated satellite heartbeat packet consumed by CraftersGate telemetry. */
    public static GateEnvelope telemetryStatus(String version, boolean installed, boolean enabled) {
        return GateEnvelope.of(GateWire.EventKind.TELEMETRY_STATUS, ZERO_UUID)
                .with(GateArg.text("CraftersBan"))
                .with(GateArg.text(nonNull(version)))
                .with(GateArg.of(installed ? 1L : 0L))
                .with(GateArg.of(enabled ? 1L : 0L));
    }

    public static GateEnvelope storeConfig(
            int backend,
            String host,
            int port,
            String database,
            String user,
            String password,
            boolean useSsl,
            String sqlitePath) {
        return GateEnvelope.of(GateWire.BanEvent.STORE_CONFIG, ZERO_UUID)
                .with(GateArg.of(backend))
                .with(GateArg.text(nonNull(host)))
                .with(GateArg.of(port))
                .with(GateArg.text(nonNull(database)))
                .with(GateArg.text(nonNull(user)))
                .with(GateArg.text(nonNull(password)))
                .with(GateArg.of(useSsl ? 1L : 0L))
                .with(GateArg.text(nonNull(sqlitePath)));
    }

    public static GateEnvelope punishApply(Punishment p) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_APPLY, subjectOrZero(p.getUuid()))
                .with(GateArg.of(toWireType(p.getType())))
                .with(GateArg.text(nonNull(p.getName())))
                .with(GateArg.text(nonNull(p.getIp())))
                .with(GateArg.text(nonNull(p.getReason())))
                .with(GateArg.text(p.getStaffUuid() != null ? p.getStaffUuid().toString() : ""))
                .with(GateArg.text(nonNull(p.getStaffName())))
                .with(GateArg.text(nonNull(p.getServer())))
                .with(GateArg.of(p.getDuration()))
                .with(GateArg.of(p.getStart() > 0 ? p.getStart() : System.currentTimeMillis()))
                .with(GateArg.of(p.isSilent() ? 1L : 0L));
    }

    public static GateEnvelope punishDeactivate(int id, UUID removedBy, String removedByName, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_DEACTIVATE, ZERO_UUID)
                .with(GateArg.of(id))
                .with(GateArg.text(removedBy != null ? removedBy.toString() : ""))
                .with(GateArg.text(nonNull(removedByName)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishDeactivateActive(
            UUID targetUuid, PunishmentType type, String ip, UUID removedBy, String removedByName, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_DEACTIVATE_ACTIVE, subjectOrZero(targetUuid))
                .with(GateArg.of(toWireType(type)))
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.text(removedBy != null ? removedBy.toString() : ""))
                .with(GateArg.text(nonNull(removedByName)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishGetActive(UUID uuid, PunishmentType type, String ip, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_GET_ACTIVE, subjectOrZero(uuid))
                .with(GateArg.of(toWireType(type)))
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishGetById(int id) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_GET_BY_ID, ZERO_UUID)
                .with(GateArg.of(id));
    }

    public static GateEnvelope punishHistory(UUID uuid, PunishmentType typeFilter, int page, int pageSize) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_HISTORY, subjectOrZero(uuid))
                .with(GateArg.of(toWireType(typeFilter)))
                .with(GateArg.of(Math.max(0, page)))
                .with(GateArg.of(Math.max(1, pageSize)));
    }

    public static GateEnvelope punishDeleteAllHistory() {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_DELETE_HISTORY, ZERO_UUID)
                .with(GateArg.of(0L))
                .with(GateArg.of(0L));
    }

    public static GateEnvelope punishDeleteSanctionById(int sanctionId) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_DELETE_HISTORY, ZERO_UUID)
                .with(GateArg.of(1L))
                .with(GateArg.of(sanctionId));
    }

    public static GateEnvelope punishDeletePlayerHistory(UUID uuid) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_DELETE_HISTORY, subjectOrZero(uuid))
                .with(GateArg.of(2L))
                .with(GateArg.of(0L));
    }

    public static GateEnvelope punishActiveList(PunishmentType type, int page, int pageSize, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_ACTIVE_LIST, ZERO_UUID)
                .with(GateArg.of(toWireType(type)))
                .with(GateArg.of(Math.max(0, page)))
                .with(GateArg.of(Math.max(1, pageSize)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishRecentHistory(int page, int pageSize) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_RECENT_HISTORY, ZERO_UUID)
                .with(GateArg.of(Math.max(0, page)))
                .with(GateArg.of(Math.max(1, pageSize)));
    }

    public static GateEnvelope punishByStaff(UUID staffUuid, int limit, long sinceMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_BY_STAFF, subjectOrZero(staffUuid))
                .with(GateArg.of(Math.max(1, limit)))
                .with(GateArg.of(Math.max(0L, sinceMs)))
                .with(GateArg.text(staffUuid != null ? staffUuid.toString() : ZERO_UUID.toString()));
    }

    public static GateEnvelope punishDeactivateByStaff(
            UUID staffUuid, long sinceMs, UUID removedBy, String removedByName, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_DEACTIVATE_BY_STAFF, subjectOrZero(staffUuid))
                .with(GateArg.of(Math.max(0L, sinceMs)))
                .with(GateArg.text(removedBy != null ? removedBy.toString() : ""))
                .with(GateArg.text(nonNull(removedByName)))
                .with(GateArg.of(nowMs))
                .with(GateArg.text(staffUuid != null ? staffUuid.toString() : ZERO_UUID.toString()));
    }

    public static GateEnvelope punishMostRecentWarn(UUID uuid, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_MOST_RECENT_WARN, subjectOrZero(uuid))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishExpireScan(long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_EXPIRE_SCAN, ZERO_UUID)
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishStats(UUID targetUuid) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_STATS, ZERO_UUID)
                .with(GateArg.text(targetUuid != null ? targetUuid.toString() : ""));
    }

    public static GateEnvelope punishCounts(UUID targetUuid, PunishmentType type, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_COUNTS, subjectOrZero(targetUuid))
                .with(GateArg.of(toWireType(type)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope punishNextTypeId(PunishmentType type, boolean permanent) {
        return GateEnvelope.of(GateWire.BanEvent.PUNISH_NEXT_TYPE_ID, ZERO_UUID)
                .with(GateArg.of(toWireType(type)))
                .with(GateArg.of(permanent ? 1L : 0L));
    }

    public static GateEnvelope playerIpUpsert(UUID uuid, String name, String ip, long nowMs) {
        return GateEnvelope.of(GateWire.BanEvent.PLAYER_IP_UPSERT, subjectOrZero(uuid))
                .with(GateArg.text(nonNull(name)))
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope playerGetData(UUID uuid, String name) {
        return GateEnvelope.of(GateWire.BanEvent.PLAYER_GET_DATA, subjectOrZero(uuid))
                .with(GateArg.text(nonNull(name)));
    }

    public static GateEnvelope playerKnownIps(UUID uuid) {
        return GateEnvelope.of(GateWire.BanEvent.PLAYER_KNOWN_IPS, subjectOrZero(uuid));
    }

    public static GateEnvelope playerAlts(String ip) {
        return GateEnvelope.of(GateWire.BanEvent.PLAYER_ALTS, ZERO_UUID)
                .with(GateArg.text(nonNull(ip)));
    }

    public static GateEnvelope dbReset() {
        return GateEnvelope.of(GateWire.BanEvent.DB_RESET, ZERO_UUID);
    }

    public static GateEnvelope checkLogin(UUID uuid, String ip, String serverName, long nowMs, boolean bypass) {
        return GateEnvelope.of(GateWire.BanEvent.CHECK_LOGIN, subjectOrZero(uuid))
                .withFlags(bypass ? GateWire.BanFlags.LOCKDOWN_BYPASS : 0)
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.text(nonNull(serverName)))
                .with(GateArg.of(nowMs));
    }

    public static GateEnvelope checkChat(UUID uuid, String message, boolean mutechatBypass, boolean shadowbanImmune) {
        int flags = (mutechatBypass ? GateWire.BanFlags.MUTECHAT_BYPASS : 0)
                | (shadowbanImmune ? GateWire.BanFlags.SHADOWBAN_IMMUNE : 0);
        return GateEnvelope.of(GateWire.BanEvent.CHECK_CHAT, subjectOrZero(uuid))
                .withFlags(flags)
                .with(GateArg.text(nonNull(message)));
    }

    public static GateEnvelope setLockdown(
            boolean global, boolean enabled, String server, String reason, String staff) {
        return GateEnvelope.of(GateWire.BanEvent.SET_LOCKDOWN, ZERO_UUID)
                .with(GateArg.of(global ? 1L : 0L))
                .with(GateArg.of(enabled ? 1L : 0L))
                .with(GateArg.text(nonNull(server)))
                .with(GateArg.text(nonNull(reason)))
                .with(GateArg.text(nonNull(staff)));
    }

    public static GateEnvelope setMutechat(boolean enabled, String staff) {
        return GateEnvelope.of(GateWire.BanEvent.SET_MUTECHAT, ZERO_UUID)
                .with(GateArg.of(enabled ? 1L : 0L))
                .with(GateArg.text(nonNull(staff)));
    }

    public static GateEnvelope setShadowban(UUID uuid, boolean enabled, String targetName, String staff) {
        return GateEnvelope.of(GateWire.BanEvent.SET_SHADOWBAN, subjectOrZero(uuid))
                .with(GateArg.of(enabled ? 1L : 0L))
                .with(GateArg.text(nonNull(targetName)))
                .with(GateArg.text(nonNull(staff)));
    }

    public static GateEnvelope parseDuration(String input) {
        return GateEnvelope.of(GateWire.BanEvent.PARSE_DURATION, ZERO_UUID)
                .with(GateArg.text(nonNull(input)));
    }

    public static GateEnvelope formatDuration(long millis) {
        return GateEnvelope.of(GateWire.BanEvent.FORMAT_DURATION, ZERO_UUID)
                .with(GateArg.of(millis));
    }

    public static GateEnvelope validateInput(int kind, String value) {
        return GateEnvelope.of(GateWire.BanEvent.VALIDATE_INPUT, ZERO_UUID)
                .with(GateArg.of(kind))
                .with(GateArg.text(nonNull(value)));
    }

    public static GateEnvelope resolveTrack(int pastOffenses, String spec) {
        return GateEnvelope.of(GateWire.BanEvent.RESOLVE_TRACK, ZERO_UUID)
                .with(GateArg.of(pastOffenses))
                .with(GateArg.text(nonNull(spec)));
    }

    public static GateEnvelope evaluateExternalForm(
            int flags,
            String jsonEnvelope,
            long nowMs,
            String allowedCsv,
            int maxHours,
            String authorizedCsv) {
        return GateEnvelope.of(GateWire.BanEvent.EVALUATE_EXTERNAL_FORM, ZERO_UUID)
                .withFlags(flags)
                .with(GateArg.text(nonNull(jsonEnvelope)))
                .with(GateArg.of(nowMs))
                .with(GateArg.text(nonNull(allowedCsv)))
                .with(GateArg.of(maxHours))
                .with(GateArg.text(nonNull(authorizedCsv)));
    }

    public static List<Punishment> extractPunishments(GateDecision decision) {
        List<Punishment> out = new ArrayList<>();
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.PUNISHMENT_RECORD) {
                toPunishment(effect).ifPresent(out::add);
            }
        }
        return out;
    }

    public static Optional<Punishment> extractFirstPunishment(GateDecision decision) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.PUNISHMENT_RECORD) {
                Optional<Punishment> p = toPunishment(effect);
                if (p.isPresent()) {
                    return p;
                }
            }
        }
        return Optional.empty();
    }

    public static List<PlayerData> extractPlayers(GateDecision decision) {
        List<PlayerData> out = new ArrayList<>();
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.PLAYER_DATA) {
                toPlayerData(effect).ifPresent(out::add);
            }
        }
        return out;
    }

    public static Optional<PlayerData> extractFirstPlayer(GateDecision decision) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.PLAYER_DATA) {
                Optional<PlayerData> data = toPlayerData(effect);
                if (data.isPresent()) {
                    return data;
                }
            }
        }
        return Optional.empty();
    }

    public static Optional<BanCounts> extractCounts(GateDecision decision) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.BAN_COUNT && effect.args().size() >= 3) {
                return Optional.of(new BanCounts(
                        (int) asLong(effect.args().get(0)),
                        (int) asLong(effect.args().get(1)),
                        (int) asLong(effect.args().get(2))));
            }
        }
        return Optional.empty();
    }

    public static Optional<BanStats> extractStats(GateDecision decision) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.BAN_STATS && effect.args().size() >= 11) {
                List<GateArg> a = effect.args();
                return Optional.of(new BanStats(
                        (int) asLong(a.get(0)),
                        (int) asLong(a.get(1)),
                        (int) asLong(a.get(2)),
                        (int) asLong(a.get(3)),
                        (int) asLong(a.get(4)),
                        (int) asLong(a.get(5)),
                        (int) asLong(a.get(6)),
                        (int) asLong(a.get(7)),
                        (int) asLong(a.get(8)),
                        (int) asLong(a.get(9)),
                        (int) asLong(a.get(10)),
                        a.size() > 11 ? (int) asLong(a.get(11)) : 0,
                        a.size() > 12 ? (int) asLong(a.get(12)) : 0,
                        a.size() > 13 ? (int) asLong(a.get(13)) : 0,
                        a.size() > 14 ? (int) asLong(a.get(14)) : 0,
                        a.size() > 15 ? (int) asLong(a.get(15)) : 0));
            }
        }
        return Optional.empty();
    }

    public static Optional<TrackResolution> extractTrack(GateDecision decision) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.TRACK_RESOLVED && effect.args().size() >= 5) {
                List<GateArg> a = effect.args();
                return Optional.of(new TrackResolution(
                        (int) asLong(a.get(0)),
                        fromWireType((int) asLong(a.get(1))),
                        asLong(a.get(2)),
                        asLong(a.get(3)) != 0,
                        asText(a.get(4))));
            }
        }
        return Optional.empty();
    }

    public static Optional<ExternalFormData> extractExternalForm(GateDecision decision) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.EXTERNAL_FORM_PARSED && effect.args().size() >= 6) {
                List<GateArg> a = effect.args();
                return Optional.of(new ExternalFormData(
                        asText(a.get(0)),
                        asText(a.get(1)),
                        fromWireType((int) asLong(a.get(2))),
                        asLong(a.get(3)),
                        asText(a.get(4)),
                        asLong(a.get(5))));
            }
        }
        return Optional.empty();
    }

    public static long extractAckId(GateDecision decision, long fallback) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.ACK && effect.args().size() >= 2) {
                return asLong(effect.args().get(1));
            }
        }
        return fallback;
    }

    public static long extractAckSecondary(GateDecision decision, long fallback) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.ACK && effect.args().size() >= 3) {
                return asLong(effect.args().get(2));
            }
        }
        return fallback;
    }

    public static List<String> extractDiscordActions(GateDecision decision) {
        List<String> out = new ArrayList<>();
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.DISCORD_ACTION && !effect.args().isEmpty()) {
                String json = asText(effect.args().get(0));
                if (!json.isEmpty()) {
                    out.add(json);
                }
            }
        }
        return out;
    }

    public static String extractFailureDetail(GateDecision decision, String fallback) {
        for (GateEffect effect : decision.effects()) {
            if (effect.kind() == GateWire.BanEffect.FAILURE && effect.args().size() >= 2) {
                String detail = asText(effect.args().get(1));
                if (!detail.isEmpty()) {
                    return detail;
                }
            }
        }
        return decision.reason() != null ? decision.reason() : fallback;
    }

    public static Optional<Punishment> toPunishment(GateEffect effect) {
        if (effect.args().size() < 17) {
            return Optional.empty();
        }
        List<GateArg> a = effect.args();
        PunishmentImpl p = new PunishmentImpl();
        p.setId((int) asLong(a.get(0)));
        p.setTypeId((int) asLong(a.get(1)));
        p.setType(fromWireType((int) asLong(a.get(2))));
        p.setUuid(parseUuid(asText(a.get(3))));
        p.setName(asText(a.get(4)));
        p.setIp(emptyToNull(asText(a.get(5))));
        p.setReason(asText(a.get(6)));
        p.setStaffUuid(parseUuid(asText(a.get(7))));
        p.setStaffName(asText(a.get(8)));
        p.setServer(asText(a.get(9)));
        p.setDuration(asLong(a.get(10)));
        p.setStart(asLong(a.get(11)));
        p.setEnd(asLong(a.get(12)));
        p.setActive(asLong(a.get(13)) != 0);
        p.setSilent(asLong(a.get(14)) != 0);
        p.setRemovedBy(parseUuid(asText(a.get(15))));
        long removedAt = asLong(a.get(16));
        p.setRemovedAt(removedAt > 0 ? removedAt : null);
        return Optional.of(p);
    }

    public static Optional<PlayerData> toPlayerData(GateEffect effect) {
        if (effect.args().size() < 4) {
            return Optional.empty();
        }
        List<GateArg> a = effect.args();
        UUID uuid = parseUuid(asText(a.get(0)));
        if (uuid == null) {
            return Optional.empty();
        }
        return Optional.of(new PlayerData(
                uuid,
                asText(a.get(1)),
                asText(a.get(2)),
                asLong(a.get(3))));
    }

    public static long asLong(GateArg arg) {
        return arg instanceof GateArg.LongValue lv ? lv.value() : 0L;
    }

    public static String asText(GateArg arg) {
        return arg instanceof GateArg.Text tv ? tv.value() : "";
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static List<String> splitUtf8Chunks(String text, int maxBytes) {
        if (text.isEmpty()) {
            return List.of("");
        }
        List<String> chunks = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int currentBytes = 0;
        for (int i = 0; i < text.length(); ) {
            int cp = text.codePointAt(i);
            int charCount = Character.charCount(cp);
            int byteLen = cp <= 0x7F ? 1 : cp <= 0x7FF ? 2 : cp <= 0xFFFF ? 3 : 4;
            if (currentBytes > 0 && currentBytes + byteLen > maxBytes) {
                chunks.add(current.toString());
                current.setLength(0);
                currentBytes = 0;
            }
            current.appendCodePoint(cp);
            currentBytes += byteLen;
            i += charCount;
        }
        if (current.length() > 0) {
            chunks.add(current.toString());
        }
        return chunks;
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isEmpty()) ? null : value;
    }
}
