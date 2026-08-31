package dev.xunknown.craftersban.managers;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.UUID;

/**
 * @deprecated This manager is a stub and is completely non-functional.
 * All punishment logic has been moved to {@link dev.xunknown.craftersban.api.PunishmentRepository}.
 * Do not use this class as it will be removed in a future version.
 */
@Deprecated
public class PunishmentManager {
    
    @Deprecated
    public void applyPunishment(Punishment punishment) {
        // Aplicar castigo al jugador
    }
    
    @Deprecated
    public void removePunishment(int id, UUID removedBy, String removedByName) {
        // Remover castigo
    }
    
    @Deprecated
    public boolean isPunished(UUID uuid, PunishmentType type) {
        // Verificar si jugador está castigado
        return false;
    }
    
    @Deprecated
    public Punishment getActivePunishment(UUID uuid, PunishmentType type) {
        // Obtener castigo activo
        return null;
    }
}
