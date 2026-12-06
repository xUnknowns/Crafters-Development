package dev.xunknown.craftersban.managers;

import com.craftersgate.api.wire.GateDecision;
import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.PunishmentRequest;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.gate.BanEnvelopes;
import dev.xunknown.craftersban.gate.BanGate;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.UUID;

/**
 * Loads track definitions from {@code settings/punishments.yml} and delegates offense-tier
 * escalation and duration resolution to Rust ({@code BanEvent.RESOLVE_TRACK}).
 */
public class TrackManager {

    private final CraftersBan plugin;

    @Inject
    public TrackManager(CraftersBan plugin) {
        this.plugin = plugin;
    }

    public PunishmentRequest.Builder calculatePunishment(
            String trackName, UUID targetUuid, String targetName) {
        FileConfiguration config = plugin.getConfigManager().getPunishmentsConfig();
        if (config == null) {
            return null;
        }

        String statColumn = config.getString("tracks." + trackName + ".stat", "temp_bans");
        PunishmentType statType = switch (statColumn) {
            case "warns" -> PunishmentType.WARN;
            case "mutes" -> PunishmentType.MUTE;
            case "kicks" -> PunishmentType.KICK;
            default -> PunishmentType.BAN;
        };

        int pastOffenses = plugin.getPunishmentRepository().countPlayerPunishments(targetUuid, statType);
        ConfigurationSection trackSection = config.getConfigurationSection("tracks." + trackName + ".offenses");
        if (trackSection == null) {
            return null;
        }

        StringBuilder spec = new StringBuilder();
        for (String key : trackSection.getKeys(false)) {
            ConfigurationSection levelSection = trackSection.getConfigurationSection(key);
            if (levelSection == null) {
                continue;
            }
            String typeStr = levelSection.getString("type", "WARN").replace('\t', ' ').replace('\n', ' ');
            String durStr = levelSection.getString("duration", "0s").replace('\t', ' ').replace('\n', ' ');
            String reason = levelSection.getString("reason", "Violated rules").replace('\t', ' ').replace('\n', ' ');
            spec.append(key).append('\t')
                    .append(typeStr).append('\t')
                    .append(durStr).append('\t')
                    .append(reason).append('\n');
        }

        BanGate gate = plugin.getBanGate();
        if (gate == null) {
            return null;
        }
        GateDecision decision = gate.send(BanEnvelopes.resolveTrack(pastOffenses, spec.toString()));
        if (!decision.allowed()) {
            return null;
        }
        BanEnvelopes.TrackResolution resolved = BanEnvelopes.extractTrack(decision).orElse(null);
        if (resolved == null) {
            return null;
        }

        PunishmentRequest.Builder builder = PunishmentRequest.builder()
                .target(targetUuid)
                .targetName(targetName)
                .type(resolved.type())
                .reason(resolved.reason());

        if (resolved.permanent()) {
            builder.permanent();
        } else {
            builder.duration(resolved.durationMs());
        }
        return builder;
    }
}
