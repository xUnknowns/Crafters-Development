package dev.xunknown.crafterslogin.velocity;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cache in-memory de jugadores premium (Velocity)
 * Usa un Set thread-safe para evitar problemas con null
 */
public class PremiumCacheManager {

    // Solo necesitamos saber "es premium" (el UUID se obtiene después en onLogin)
    private final ConcurrentHashMap.KeySetView<String, Boolean> premiumPlayers = ConcurrentHashMap.newKeySet();

    /**
     * Marca al jugador como premium (funciona con UUID null o real)
     */
    public void markAsPremium(String username, UUID mojangUuid) {
        if (username == null || username.isBlank()) return;
        premiumPlayers.add(username.toLowerCase().trim());
        // El UUID solo se usa en onLogin, aquí solo marcamos el flag
    }

    /**
     * Verifica si el jugador está marcado como premium
     */
    public boolean isPremium(String username) {
        if (username == null || username.isBlank()) return false;
        return premiumPlayers.contains(username.toLowerCase().trim());
    }

    /**
     * Limpia el estado premium de un jugador
     */
    public void clearPremium(String username) {
        if (username != null && !username.isBlank()) {
            premiumPlayers.remove(username.toLowerCase().trim());
        }
    }

    /**
     * Limpia toda la caché (reinicio del proxy)
     */
    public void clearAll() {
        premiumPlayers.clear();
    }
}