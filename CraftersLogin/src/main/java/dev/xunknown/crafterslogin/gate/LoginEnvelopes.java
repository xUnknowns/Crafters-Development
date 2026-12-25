package dev.xunknown.crafterslogin.gate;

import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersgate.api.wire.GateWire;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import dev.xunknown.crafterslogin.models.SessionData;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Envelope builders and effect extractors for the {@code CraftersLogin} domain inside CraftersGate.
 */
public final class LoginEnvelopes {

    public static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private LoginEnvelopes() {}

    public static GateEnvelope config(String version, boolean telemetryEnabled) {
        return GateEnvelope.of(GateWire.LoginEvent.CONFIG, ZERO_UUID)
                .with(GateArg.text(nonNull(version)))
                .with(GateArg.integer(telemetryEnabled ? 1L : 0L));
    }

    public static GateEnvelope telemetryStatus(String version, boolean installed, boolean telemetryEnabled) {
        return GateEnvelope.of(GateWire.EventKind.TELEMETRY_STATUS, ZERO_UUID)
                .with(GateArg.text("CraftersLogin"))
                .with(GateArg.text(nonNull(version)))
                .with(GateArg.integer(installed ? 1L : 0L))
                .with(GateArg.integer(telemetryEnabled ? 1L : 0L));
    }

    public static GateEnvelope bruteForceCheck(String ip, long nowMs) {
        return GateEnvelope.of(GateWire.LoginEvent.BRUTEFORCE_CHECK, ZERO_UUID)
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.integer(nowMs));
    }

    public static GateEnvelope bruteForceFail(
            String ip, long nowMs, int maxBeforeWarn, int tempBanMins, boolean permBanAfter10) {
        return GateEnvelope.of(GateWire.LoginEvent.BRUTEFORCE_FAIL, ZERO_UUID)
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.integer(nowMs))
                .with(GateArg.integer(maxBeforeWarn))
                .with(GateArg.integer(tempBanMins))
                .with(GateArg.integer(permBanAfter10 ? 1L : 0L));
    }

    public static GateEnvelope bruteForceSuccess(String ip) {
        return GateEnvelope.of(GateWire.LoginEvent.BRUTEFORCE_SUCCESS, ZERO_UUID)
                .with(GateArg.text(nonNull(ip)));
    }

    public static GateEnvelope passwordValidate(
            String username,
            String password,
            boolean enabled,
            int minLength,
            boolean requireNumber,
            boolean requireSpecial,
            boolean preventUsername) {
        return GateEnvelope.of(GateWire.LoginEvent.PASSWORD_VALIDATE, ZERO_UUID)
                .with(GateArg.text(nonNull(username)))
                .with(GateArg.text(nonNull(password)))
                .with(GateArg.integer(enabled ? 1L : 0L))
                .with(GateArg.integer(minLength))
                .with(GateArg.integer(requireNumber ? 1L : 0L))
                .with(GateArg.integer(requireSpecial ? 1L : 0L))
                .with(GateArg.integer(preventUsername ? 1L : 0L));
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
        return GateEnvelope.of(GateWire.LoginEvent.STORE_CONFIG, ZERO_UUID)
                .with(GateArg.integer(backend))
                .with(GateArg.text(nonNull(host)))
                .with(GateArg.integer(port))
                .with(GateArg.text(nonNull(database)))
                .with(GateArg.text(nonNull(user)))
                .with(GateArg.text(nonNull(password)))
                .with(GateArg.integer(useSsl ? 1L : 0L))
                .with(GateArg.text(nonNull(sqlitePath)));
    }

    public static GateEnvelope accountCreate(PlayerAccount acc) {
        return buildAccountEnvelope(GateWire.LoginEvent.ACCOUNT_CREATE, acc);
    }

    public static GateEnvelope accountUpdate(PlayerAccount acc) {
        return buildAccountEnvelope(GateWire.LoginEvent.ACCOUNT_UPDATE, acc);
    }

    private static GateEnvelope buildAccountEnvelope(int kind, PlayerAccount acc) {
        UUID subject = acc.getOfflineUuid() != null ? acc.getOfflineUuid() : ZERO_UUID;
        return GateEnvelope.of(kind, subject)
                .with(GateArg.text(nonNull(acc.getUsername())))
                .with(GateArg.text(nonNull(acc.getUsernameLower())))
                .with(GateArg.text(subject.toString()))
                .with(GateArg.text(acc.getMojangUuid() != null ? acc.getMojangUuid().toString() : ""))
                .with(GateArg.text(nonNull(acc.getPassword())))
                .with(GateArg.integer(acc.isPremium() ? 1L : 0L))
                .with(GateArg.text(nonNull(acc.getEmail())))
                .with(GateArg.text(nonNull(acc.getLastIp())))
                .with(GateArg.text(nonNull(acc.getRegistrationIp())))
                .with(GateArg.integer(acc.isAutoLoginEnabled() ? 1L : 0L))
                .with(GateArg.integer(acc.getAutoLoginUntil()))
                .with(GateArg.integer(acc.getLastSeen()))
                .with(GateArg.integer(acc.getRegistrationDate()))
                .with(GateArg.integer(acc.getTotalLogins()))
                .with(GateArg.integer(acc.getFailedAttempts()))
                .with(GateArg.text(nonNull(acc.getSettings())))
                .with(GateArg.text(nonNull(acc.getTotpSecret())))
                .with(GateArg.text(nonNull(acc.getSecretAnswer())));
    }

    public static GateEnvelope accountDelete(UUID uuid) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_DELETE, subject)
                .with(GateArg.text(subject.toString()));
    }

    public static GateEnvelope accountGetByUuid(UUID uuid) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_GET_BY_UUID, subject)
                .with(GateArg.text(subject.toString()));
    }

    public static GateEnvelope accountGetByName(String username) {
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_GET_BY_NAME, ZERO_UUID)
                .with(GateArg.text(nonNull(username)));
    }

    public static GateEnvelope accountByIp(String ip) {
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_BY_IP, ZERO_UUID)
                .with(GateArg.text(nonNull(ip)));
    }

    public static GateEnvelope accountCountByIp(String ip) {
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_COUNT_BY_IP, ZERO_UUID)
                .with(GateArg.text(nonNull(ip)));
    }

    public static GateEnvelope accountCounts() {
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_COUNTS, ZERO_UUID);
    }

    public static GateEnvelope accountListPage(int limit, int offset) {
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_LIST_PAGE, ZERO_UUID)
                .with(GateArg.integer(limit))
                .with(GateArg.integer(offset));
    }

    public static GateEnvelope accountIncrementFailed(UUID uuid) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_INCREMENT_FAILED, subject)
                .with(GateArg.text(subject.toString()));
    }

    public static GateEnvelope accountResetFailed(UUID uuid) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_RESET_FAILED, subject)
                .with(GateArg.text(subject.toString()));
    }

    public static GateEnvelope accountUpdateLastSeen(UUID uuid, String ip, long nowMs) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_UPDATE_LAST_SEEN, subject)
                .with(GateArg.text(subject.toString()))
                .with(GateArg.text(nonNull(ip)))
                .with(GateArg.integer(nowMs));
    }

    public static GateEnvelope accountIncrementLogins(UUID uuid) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_INCREMENT_LOGINS, subject)
                .with(GateArg.text(subject.toString()));
    }

    public static GateEnvelope accountPurgeInactive(long cutoffMs) {
        return GateEnvelope.of(GateWire.LoginEvent.ACCOUNT_PURGE_INACTIVE, ZERO_UUID)
                .with(GateArg.integer(cutoffMs));
    }

    public static GateEnvelope sessionCreate(SessionData session) {
        UUID subject = session.getUuid() != null ? session.getUuid() : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.SESSION_CREATE, subject)
                .with(GateArg.text(subject.toString()))
                .with(GateArg.text(nonNull(session.getSessionToken())))
                .with(GateArg.text(nonNull(session.getIp())))
                .with(GateArg.integer(session.getCreatedAt()))
                .with(GateArg.integer(session.getExpiresAt()));
    }

    public static GateEnvelope sessionDelete(UUID uuid) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.SESSION_DELETE, subject)
                .with(GateArg.text(subject.toString()));
    }

    public static GateEnvelope sessionGet(UUID uuid, long nowMs) {
        UUID subject = uuid != null ? uuid : ZERO_UUID;
        return GateEnvelope.of(GateWire.LoginEvent.SESSION_GET, subject)
                .with(GateArg.text(subject.toString()))
                .with(GateArg.integer(nowMs));
    }

    public static GateEnvelope serverIdGetOrCreate(long nowMs) {
        return GateEnvelope.of(GateWire.LoginEvent.SERVER_ID_GET_OR_CREATE, ZERO_UUID)
                .with(GateArg.integer(nowMs));
    }

    public static GateEnvelope premiumSet(String username, UUID mojangUuid, boolean enabled, long nowMs) {
        return GateEnvelope.of(GateWire.LoginEvent.PREMIUM_SET, ZERO_UUID)
                .with(GateArg.text(nonNull(username)))
                .with(GateArg.text(mojangUuid != null ? mojangUuid.toString() : ""))
                .with(GateArg.integer(enabled ? 1L : 0L))
                .with(GateArg.integer(nowMs));
    }

    public static GateEnvelope premiumGet(String username) {
        return GateEnvelope.of(GateWire.LoginEvent.PREMIUM_GET, ZERO_UUID)
                .with(GateArg.text(nonNull(username)));
    }

    // ── Extractors ─────────────────────────────────────────────────────────

    public static Optional<PlayerAccount> extractFirstAccount(GateDecision decision) {
        List<PlayerAccount> list = extractAccounts(decision);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(0));
    }

    public static List<PlayerAccount> extractAccounts(GateDecision decision) {
        List<PlayerAccount> list = new ArrayList<>();
        if (decision == null) return list;
        for (GateEffect eff : decision.effects()) {
            if (eff.kind() == GateWire.LoginEffect.ACCOUNT_RECORD) {
                PlayerAccount acc = decodeAccount(eff);
                if (acc != null) list.add(acc);
            }
        }
        return list;
    }

    public static Optional<SessionData> extractSession(GateDecision decision) {
        if (decision == null) return Optional.empty();
        for (GateEffect eff : decision.effects()) {
            if (eff.kind() == GateWire.LoginEffect.SESSION_RECORD) {
                UUID uuid = parseUuid(textArg(eff, 0));
                if (uuid == null) continue;
                return Optional.of(new SessionData(
                        uuid,
                        textArg(eff, 1),
                        textArg(eff, 2),
                        longArg(eff, 3),
                        longArg(eff, 4)));
            }
        }
        return Optional.empty();
    }

    public static AccountCounts extractCounts(GateDecision decision) {
        if (decision != null) {
            for (GateEffect eff : decision.effects()) {
                if (eff.kind() == GateWire.LoginEffect.ACCOUNT_COUNTS) {
                    return new AccountCounts(
                            (int) longArg(eff, 0),
                            (int) longArg(eff, 1),
                            (int) longArg(eff, 2));
                }
            }
        }
        return new AccountCounts(0, 0, 0);
    }

    public static BruteForceStatus extractBruteForceStatus(GateDecision decision) {
        if (decision != null) {
            for (GateEffect eff : decision.effects()) {
                if (eff.kind() == GateWire.LoginEffect.BRUTEFORCE_STATUS) {
                    return new BruteForceStatus(
                            longArg(eff, 0) != 0,
                            longArg(eff, 1),
                            longArg(eff, 2) != 0,
                            (int) longArg(eff, 3));
                }
            }
        }
        return new BruteForceStatus(false, 0, false, 0);
    }

    public static Optional<PremiumInfo> extractPremiumInfo(GateDecision decision) {
        if (decision == null) return Optional.empty();
        for (GateEffect eff : decision.effects()) {
            if (eff.kind() == GateWire.LoginEffect.PREMIUM_INFO) {
                return Optional.of(new PremiumInfo(longArg(eff, 0) != 0, parseUuid(textArg(eff, 1))));
            }
        }
        return Optional.empty();
    }

    public static long extractAckValue(GateDecision decision, long fallback) {
        if (decision != null) {
            for (GateEffect eff : decision.effects()) {
                if (eff.kind() == GateWire.LoginEffect.ACK) {
                    return longArg(eff, 0);
                }
            }
        }
        return fallback;
    }

    public static String extractAckDetail(GateDecision decision, String fallback) {
        if (decision != null) {
            for (GateEffect eff : decision.effects()) {
                if (eff.kind() == GateWire.LoginEffect.ACK) {
                    String detail = textArg(eff, 1);
                    if (!detail.isEmpty()) return detail;
                }
            }
        }
        return fallback;
    }

    public static String extractFailureDetail(GateDecision decision, String fallback) {
        if (decision != null) {
            for (GateEffect eff : decision.effects()) {
                if (eff.kind() == GateWire.LoginEffect.FAILURE) {
                    String detail = textArg(eff, 1);
                    if (!detail.isEmpty()) return detail;
                    String code = textArg(eff, 0);
                    if (!code.isEmpty()) return code;
                }
            }
            if (decision.reason() != null && !decision.reason().isBlank()) {
                return decision.reason();
            }
        }
        return fallback != null ? fallback : "Unknown CraftersGate failure";
    }

    private static PlayerAccount decodeAccount(GateEffect eff) {
        PlayerAccount acc = new PlayerAccount();
        acc.setId((int) longArg(eff, 0));
        acc.setUsername(textArg(eff, 1));
        acc.setUsernameLower(textArg(eff, 2));
        acc.setOfflineUuid(parseUuid(textArg(eff, 3)));
        acc.setMojangUuid(parseUuid(textArg(eff, 4)));
        acc.setPassword(emptyToNull(textArg(eff, 5)));
        acc.setPremium(longArg(eff, 6) != 0);
        acc.setEmail(emptyToNull(textArg(eff, 7)));
        acc.setLastIp(emptyToNull(textArg(eff, 8)));
        acc.setRegistrationIp(emptyToNull(textArg(eff, 9)));
        acc.setAutoLoginEnabled(longArg(eff, 10) != 0);
        acc.setAutoLoginUntil(longArg(eff, 11));
        acc.setLastSeen(longArg(eff, 12));
        acc.setRegistrationDate(longArg(eff, 13));
        acc.setTotalLogins((int) longArg(eff, 14));
        acc.setFailedAttempts((int) longArg(eff, 15));
        acc.setSettings(emptyToNull(textArg(eff, 16)));
        acc.setTotpSecret(emptyToNull(textArg(eff, 17)));
        acc.setSecretAnswer(emptyToNull(textArg(eff, 18)));
        return acc;
    }

    private static String textArg(GateEffect eff, int index) {
        if (index >= eff.args().size()) return "";
        return eff.args().get(index) instanceof GateArg.Text t ? t.value() : "";
    }

    private static long longArg(GateEffect eff, int index) {
        if (index >= eff.args().size()) return 0L;
        return eff.args().get(index) instanceof GateArg.Long l ? l.value() : 0L;
    }

    private static UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) return null;
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String emptyToNull(String value) {
        return (value == null || value.isEmpty()) ? null : value;
    }

    private static String nonNull(String value) {
        return value == null ? "" : value;
    }

    public record AccountCounts(int totalAccounts, int premiumAccounts, int sessionCount) {}

    public record BruteForceStatus(boolean blocked, long remainingMinutes, boolean permanent, int failedAttempts) {}

    public record PremiumInfo(boolean enabled, UUID mojangUuid) {}
}
