package dev.xunknown.craftersban.managers;

import dev.xunknown.craftersban.api.models.Punishment;
import org.bukkit.Bukkit;

public class PunishmentLogger {
    
    public void log(Punishment punishment) {
        // Registrar castigo en consola y archivos de log
        String logMessage = String.format("[%s] %s was %s by %s: %s",
            punishment.getType().toString(),
            punishment.getName(),
            getActionName(punishment.getType()),
            punishment.getStaffName(),
            punishment.getReason());
        
        Bukkit.getLogger().info(logMessage);
        
        // También podría guardar en archivo de log
        // saveToFile(logMessage);
    }
    
    private String getActionName(dev.xunknown.craftersban.api.models.PunishmentType type) {
        switch (type) {
            case BAN:    return "banned";
            case MUTE:   return "muted";
            case WARN:   return "warned";
            case KICK:   return "kicked";
            case IP_BAN:  return "IP banned";
            case IP_MUTE: return "IP muted";
            default:     return "punished";
        }
    }
}
