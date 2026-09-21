package net.craftersdev.anticheat.bukkit.papi;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

public class AnticheatExpansion extends PlaceholderExpansion {

    private final CraftersAntiCheatCore core;
    private final String version;
    private static final DateTimeFormatter ISO_FMT = DateTimeFormatter.ISO_LOCAL_DATE_TIME;

    public AnticheatExpansion(CraftersAntiCheatCore core, String version) {
        this.core = core;
        this.version = version;
    }

    @Override
    public @NotNull String getIdentifier() {
        return "craftersanticheat";
    }

    @Override
    public @NotNull String getAuthor() {
        return "CraftersDev";
    }

    @Override
    public @NotNull String getVersion() {
        return version;
    }

    @Override
    public boolean canRegister() {
        return true;
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public @Nullable String onPlaceholderRequest(Player p, @NotNull String params) {
        if (p == null) {
            return "";
        }
        IPlayerData data = core.getPlayerData(p.getUniqueId());
        if (data == null) {
            return "";
        }
        double trust = data.getTrustScore();
        return switch (params.toLowerCase()) {
            case "trust_score" -> String.format("%.2f", trust);
            case "status" -> resolveStatus(trust);
            case "violations_total" -> String.valueOf(sumAllViolations(data));
            case "violations_combat" -> String.valueOf(categoryVls(data, CheckCategory.COMBAT));
            case "violations_movement" -> String.valueOf(categoryVls(data, CheckCategory.MOVEMENT));
            case "violations_world" -> String.valueOf(categoryVls(data, CheckCategory.WORLD));
            case "violations_inventory" -> String.valueOf(categoryVls(data, CheckCategory.PLAYER));
            case "violations_packet" -> String.valueOf(0);
            case "violations_misc" -> String.valueOf(categoryVls(data, CheckCategory.MISC));
            case "last_flag" -> formatLastFlagTime(data);
            case "last_flag_check" -> resolveLastCheckName(data);
            default -> null;
        };
    }

    private String resolveStatus(double trust) {
        if (trust >= 90.0) return ChatColor.GREEN + "SAFE";
        if (trust >= 70.0) return ChatColor.YELLOW + "WATCH";
        if (trust >= 40.0) return ChatColor.GOLD + "SUSPECT";
        return ChatColor.RED + "FLAGGED";
    }

    private int sumAllViolations(IPlayerData data) {
        Map<CheckCategory, Integer> byCat = data.getViolationsByCategory();
        int total = 0;
        for (Integer count : byCat.values()) {
            total += count;
        }
        return total;
    }

    private int categoryVls(IPlayerData data, CheckCategory cat) {
        Map<CheckCategory, Integer> byCat = data.getViolationsByCategory();
        return byCat.getOrDefault(cat, 0);
    }

    private String formatLastFlagTime(IPlayerData data) {
        long ts = data.getLastFlagTime();
        if (ts <= 0) {
            return "None";
        }
        LocalDateTime ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ts), ZoneId.systemDefault());
        return ldt.format(ISO_FMT);
    }

    private String resolveLastCheckName(IPlayerData data) {
        String check = data.getLastFlagCheck();
        if (check == null || check.isEmpty()) {
            return "None";
        }
        return check;
    }
}
