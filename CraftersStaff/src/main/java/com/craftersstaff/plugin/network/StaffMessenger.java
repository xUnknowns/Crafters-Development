package com.craftersstaff.plugin.network;

import org.bukkit.entity.Player;
import java.util.concurrent.CompletableFuture;

public interface StaffMessenger {
    
    /**
     * Envia una actualizacion asincrona de estado al Proxy
     */
    CompletableFuture<Void> sendStaffModeUpdate(Player player, boolean inStaffMode);

    /**
     * Envia un anuncio asincrono a toda la red
     */
    CompletableFuture<Void> sendStaffBroadcast(String permission, String message, boolean includeServerName);

    /**
     * Registra los canales de mensajeria de forma segura
     */
    void registerChannels();

    /**
     * Desregistra los canales de mensajeria
     */
    void unregisterChannels();
}
