package dev.xunknown.craftersban.managers;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.UUID;

public class PunishmentManager {
    
    public void applyPunishment(Punishment punishment) {
        // Aplicar castigo al jugador
    }
    
    public void removePunishment(int id, UUID removedBy, String removedByName) {
        // Remover castigo
    }
    
    public boolean isPunished(UUID uuid, PunishmentType type) {
        // Verificar si jugador está castigado
        return false;
    }
    
    public Punishment getActivePunishment(UUID uuid, PunishmentType type) {
        // Obtener castigo activo
        return null;
    }
}
