package dev.xunknown.craftersban.api;

import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.utils.TimeFormatter;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import java.util.UUID;

public class CraftersBanPlaceholderExpansion extends PlaceholderExpansion {

    private final CraftersBan plugin;
    private final PunishmentRepository db;

    @Inject
    public CraftersBanPlaceholderExpansion(CraftersBan plugin, PunishmentRepository db) {
        this.plugin = plugin;
        this.db = db;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "craftersban";
    }

    @Override
    @SuppressWarnings("deprecation")
    public @NotNull String getAuthor() {
        return String.join(", ", plugin.getDescription().getAuthors());
    }

    @Override
    @SuppressWarnings("deprecation")
    public @NotNull String getVersion() {
        return plugin.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onRequest(OfflinePlayer player, @NotNull String params) {
        // ─── Global Server Statistics (work with or without a player) ───────────
        String key = params.toLowerCase(java.util.Locale.ROOT);
        if (key.equals("total_punishments") || key.equals("total_sanctions")) {
            return String.valueOf(db.countTotalPunishments());
        }

        if (key.equals("total_bans") || key.equals("server_bans") || key.equals("server_total_bans")) {
            return String.valueOf(db.countTotalBans());
        }

        if (key.equals("total_active_bans") || key.equals("active_bans")) {
            return String.valueOf(db.countTotalActiveBans());
        }

        if (key.equals("total_perm_bans") || key.equals("total_permanent_bans")) {
            return String.valueOf(db.countTotalPermanentBans());
        }

        if (key.equals("total_temp_bans") || key.equals("total_temporary_bans")) {
            return String.valueOf(db.countTotalTemporaryBans());
        }

        if (key.equals("total_ip_bans") || key.equals("total_ipbans")) {
            return String.valueOf(db.countTotalIpBans());
        }

        if (key.equals("total_mutes")) {
            return String.valueOf(db.countTotalMutes());
        }

        if (key.equals("total_warns")) {
            return String.valueOf(db.countTotalWarns());
        }

        if (key.equals("total_kicks")) {
            return String.valueOf(db.countTotalKicks());
        }

        if (key.equals("total_unbans")) {
            return String.valueOf(db.countTotalUnbans());
        }

        if (player == null) return "";

        UUID uuid = player.getUniqueId();
        String ip = null;
        if (player.isOnline() && player.getPlayer() != null && player.getPlayer().getAddress() != null) {
            ip = player.getPlayer().getAddress().getAddress().getHostAddress();
        }

        // ─── Ban placeholders ─────────────────────────────────────────────
        if (params.equals("is_banned")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            if (ban != null && ban.isActive()) return "true";
            Punishment ipBan = ip != null ? db.getActivePunishmentByIp(ip, PunishmentType.IP_BAN) : null;
            return String.valueOf(ipBan != null && ipBan.isActive());
        }

        if (params.equals("ban_reason")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            return ban != null && ban.isActive() ? ban.getReason() : "N/A";
        }

        if (params.equals("ban_staff")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            return ban != null && ban.isActive() ? ban.getStaffName() : "N/A";
        }

        if (params.equals("ban_expiration")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            if (ban == null || !ban.isActive()) return "N/A";
            return ban.isPermanent() ? "Permanent" : TimeFormatter.formatDate(ban.getEnd());
        }

        if (params.equals("ban_duration")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            if (ban == null || !ban.isActive()) return "N/A";
            return ban.isPermanent() ? "Permanent" : TimeFormatter.formatDuration(ban.getDuration());
        }

        if (params.equals("ban_id")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            return ban != null && ban.isActive() ? String.valueOf(ban.getTypeId()) : "N/A";
        }

        if (params.equals("ban_server")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            return ban != null && ban.isActive() ? ban.getServer() : "N/A";
        }

        if (params.equals("ban_is_permanent")) {
            Punishment ban = db.getActivePunishment(uuid, PunishmentType.BAN);
            return ban != null && ban.isActive() ? String.valueOf(ban.isPermanent()) : "false";
        }

        // ─── Requested count placeholders ────────────────────────────────
        // %craftersban_bans%  → total historical bans (BAN + IP_BAN) for this player
        if (params.equals("bans")) {
            int count = db.countPlayerPunishments(uuid, PunishmentType.BAN)
                      + db.countPlayerPunishments(uuid, PunishmentType.IP_BAN);
            return String.valueOf(count);
        }

        // %craftersban_tempbans% → total historical temporary bans for this player
        if (params.equals("tempbans")) {
            int count = db.getPlayerPunishments(uuid, PunishmentType.BAN, 0, Integer.MAX_VALUE)
                .stream().filter(p -> !p.isPermanent()).mapToInt(p -> 1).sum()
                + db.getPlayerPunishments(uuid, PunishmentType.IP_BAN, 0, Integer.MAX_VALUE)
                .stream().filter(p -> !p.isPermanent()).mapToInt(p -> 1).sum();
            return String.valueOf(count);
        }

        // %craftersban_warns% → total historical warns for this player
        if (params.equals("warns")) {
            return String.valueOf(db.countPlayerPunishments(uuid, PunishmentType.WARN));
        }

        // ─── Mute placeholders ────────────────────────────────────────────
        if (params.equals("is_muted")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            return String.valueOf(mute != null && mute.isActive());
        }

        if (params.equals("mute_reason")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            return mute != null && mute.isActive() ? mute.getReason() : "N/A";
        }

        if (params.equals("mute_staff")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            return mute != null && mute.isActive() ? mute.getStaffName() : "N/A";
        }

        if (params.equals("mute_expiration")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            if (mute == null || !mute.isActive()) return "N/A";
            return mute.isPermanent() ? "Permanent" : TimeFormatter.formatDate(mute.getEnd());
        }

        if (params.equals("mute_duration")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            if (mute == null || !mute.isActive()) return "N/A";
            return mute.isPermanent() ? "Permanent" : TimeFormatter.formatDuration(mute.getDuration());
        }

        if (params.equals("mute_id")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            return mute != null && mute.isActive() ? String.valueOf(mute.getTypeId()) : "N/A";
        }

        if (params.equals("mute_is_permanent")) {
            Punishment mute = db.getActivePunishment(uuid, PunishmentType.MUTE);
            return mute != null && mute.isActive() ? String.valueOf(mute.isPermanent()) : "false";
        }

        // ─── IP-Ban placeholders ──────────────────────────────────────────
        if (params.equals("is_ip_banned")) {
            if (ip == null) return "false";
            Punishment ban = db.getActivePunishmentByIp(ip, PunishmentType.IP_BAN);
            return String.valueOf(ban != null && ban.isActive());
        }

        if (params.equals("is_ip_muted")) {
            if (ip == null) return "false";
            Punishment mute = db.getActivePunishmentByIp(ip, PunishmentType.IP_MUTE);
            return String.valueOf(mute != null && mute.isActive());
        }

        // ─── Shadow ban ───────────────────────────────────────────────────
        if (params.equals("is_shadowbanned")) {
            boolean shadowBanned = plugin.getShadowBanManager() != null
                && plugin.getShadowBanManager().isShadowBanned(uuid);
            return String.valueOf(shadowBanned);
        }

        // ─── Statistics placeholders ──────────────────────────────────────
        if (params.equals("player_total_sanctions") || params.equals("player_total_punishments")) {
            return String.valueOf(db.getHistoryCount(uuid));
        }

        if (params.equals("player_perm_bans") || params.equals("player_permanent_bans")) {
            return String.valueOf(db.getPlayerPunishments(uuid, PunishmentType.BAN, 0, Integer.MAX_VALUE)
                .stream().filter(Punishment::isPermanent).count());
        }

        if (params.equals("player_temp_bans") || params.equals("player_temporary_bans")) {
            return String.valueOf(db.getPlayerPunishments(uuid, PunishmentType.BAN, 0, Integer.MAX_VALUE)
                .stream().filter(p -> !p.isPermanent()).count());
        }

        if (params.equals("player_ip_bans")) {
            return String.valueOf(db.countPlayerPunishments(uuid, PunishmentType.IP_BAN));
        }

        if (params.equals("player_bans")) {
            return String.valueOf(db.countPlayerPunishments(uuid, PunishmentType.BAN)
                + db.countPlayerPunishments(uuid, PunishmentType.IP_BAN));
        }

        if (params.equals("player_mutes")) {
            return String.valueOf(db.countPlayerPunishments(uuid, PunishmentType.MUTE)
                + db.countPlayerPunishments(uuid, PunishmentType.IP_MUTE));
        }

        if (params.equals("player_kicks")) {
            return String.valueOf(db.countPlayerPunishments(uuid, PunishmentType.KICK));
        }

        if (params.equals("player_warns")) {
            return String.valueOf(db.countPlayerPunishments(uuid, PunishmentType.WARN));
        }

        if (params.equals("total_warns_active")) {
            return String.valueOf(db.getPlayerPunishments(uuid, PunishmentType.WARN, 0, Integer.MAX_VALUE)
                .stream().filter(p -> p.isActive()).count());
        }

        return null;
    }
}
