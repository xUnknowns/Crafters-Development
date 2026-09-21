package net.craftersdev.anticheat.bukkit.event;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.check.Severity;
import net.craftersdev.anticheat.api.data.IPlayerData;

import java.util.Map;

public record FlagContext(
        String checkName,
        CheckCategory category,
        Severity severity,
        double level,
        double trustImpact,
        Map<String, Object> details,
        IPlayerData playerData
) {}
