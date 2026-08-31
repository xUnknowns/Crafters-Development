package dev.xunknown.craftersban.managers;

import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRequest;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.utils.DurationParser;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.UUID;

/**
 * Handles the calculation of punishment tracks and automatic scaling.
 */
public class TrackManager {

    private final CraftersBan plugin;

    @Inject
    public TrackManager(CraftersBan plugin) {
        this.plugin = plugin;
    }

    /**
     * Calculates the appropriate punishment for a player based on a predefined track
     * and their number of previous offenses (queried from player_stats).
     * 
     * @param trackName The name of the track (e.g., "hacking", "chat").
     * @param targetUuid The UUID of the player being punished.
     * @param targetName The name of the player.
     * @return A PunishmentRequest.Builder pre-configured with the track's settings, or null if track not found.
     */
    public PunishmentRequest.Builder calculatePunishment(String trackName, UUID targetUuid, String targetName) {
        FileConfiguration config = plugin.getConfigManager().getPunishmentsConfig();
        if (config == null) return null;
        
        String statColumn = config.getString("tracks." + trackName + ".stat", "temp_bans");
        // Map the stat column name to the corresponding PunishmentType
        dev.xunknown.craftersban.api.models.PunishmentType statType;
        switch (statColumn) {
            case "warns":    statType = dev.xunknown.craftersban.api.models.PunishmentType.WARN; break;
            case "mutes":    statType = dev.xunknown.craftersban.api.models.PunishmentType.MUTE; break;
            case "kicks":    statType = dev.xunknown.craftersban.api.models.PunishmentType.KICK; break;
            case "perm_bans":
            case "temp_bans":
            default:         statType = dev.xunknown.craftersban.api.models.PunishmentType.BAN;  break;
        }
        int pastOffenses = plugin.getPunishmentRepository().countPlayerPunishments(targetUuid, statType);
        
        ConfigurationSection trackSection = config.getConfigurationSection("tracks." + trackName + ".offenses");
        if (trackSection == null) return null;

        int offenseLevel = pastOffenses + 1;
        
        // Find the matching offense level, or the highest available if they exceeded it
        int maxLevel = 0;
        for (String key : trackSection.getKeys(false)) {
            try {
                int level = Integer.parseInt(key);
                maxLevel = Math.max(maxLevel, level);
            } catch (NumberFormatException ignored) {}
        }
        
        if (maxLevel == 0) return null;
        
        int appliedLevel = Math.min(offenseLevel, maxLevel);
        ConfigurationSection levelSection = trackSection.getConfigurationSection(String.valueOf(appliedLevel));
        
        if (levelSection == null) return null;

        String typeStr = levelSection.getString("type", "WARN").toUpperCase();
        PunishmentType type;
        try {
            type = PunishmentType.valueOf(typeStr);
        } catch (IllegalArgumentException e) {
            type = PunishmentType.WARN;
        }

        String durationStr = levelSection.getString("duration", "0s");
        long duration = DurationParser.parse(durationStr);
        boolean isPermanent = durationStr.equalsIgnoreCase("perm") || durationStr.equalsIgnoreCase("permanent") || duration == -1L;
        
        String reason = levelSection.getString("reason", "Violated rules");

        PunishmentRequest.Builder builder = PunishmentRequest.builder()
            .target(targetUuid)
            .targetName(targetName)
            .type(type)
            .reason(reason);

        if (isPermanent) {
            builder.permanent();
        } else {
            builder.duration(duration);
        }

        return builder;
    }
}
