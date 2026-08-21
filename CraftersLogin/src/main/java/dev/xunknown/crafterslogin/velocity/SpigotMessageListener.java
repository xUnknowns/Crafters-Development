package dev.xunknown.crafterslogin.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.PluginMessageEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import com.velocitypowered.api.proxy.ServerConnection;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import org.slf4j.Logger;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.util.Optional;
import java.util.UUID;

/**
 * Listens for plugin messages from Spigot backend
 * Handles:
 * - enable-premium: Spigot notifying Velocity that a player enabled premium
 * - disable-premium: Spigot notifying Velocity to clear premium status
 */
public class SpigotMessageListener {
    private final ProxyServer server;
    private final PremiumCacheManager cacheManager;
    private final PremiumManager premiumManager;
    private final Logger logger;
    private final ChannelIdentifier premiumChannel;
    private final ChannelIdentifier verifyChannel;
    
    public SpigotMessageListener(ProxyServer server, PremiumCacheManager cacheManager, 
                                  PremiumManager premiumManager, Logger logger, 
                                  ChannelIdentifier premiumChannel, ChannelIdentifier verifyChannel) {
        this.server = server;
        this.cacheManager = cacheManager;
        this.premiumManager = premiumManager;
        this.logger = logger;
        this.premiumChannel = premiumChannel;
        this.verifyChannel = verifyChannel;
    }
    
    @Subscribe
    public void onPluginMessage(PluginMessageEvent event) {
        ChannelIdentifier channel = event.getIdentifier();
        
        // Process messages from both ServerConnection (backend) and Player
        // When backend sends via player.sendPluginMessage(), source can be Player in Velocity
        Object source = event.getSource();
        boolean isValidSource = (source instanceof ServerConnection) || (source instanceof Player);
        
        if (!isValidSource) {
            return;
        }
        
        // For Player sources, verify they have a current server connection (are connected to a backend)
        if (source instanceof Player) {
            Player player = (Player) source;
            if (!player.getCurrentServer().isPresent()) {
                return; // Player not connected to any backend, ignore
            }
        }
        
        try {
            // Handle verify channel (backend ping/pong)
            if (channel.equals(verifyChannel)) {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(event.getData()));
                String subchannel = in.readUTF();
                
                logger.info("[Verify] Received message on verify channel: " + subchannel);
                
                if ("ping".equals(subchannel)) {
                    handleBackendPing(in, event);
                }
                return;
            }
            
            // Handle premium channel (enable/disable premium)
            if (channel.equals(premiumChannel)) {
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(event.getData()));
                String subchannel = in.readUTF();
                
                // Log para confirmar recepción del mensaje
                logger.info("[Premium] Mensaje recibido del backend: " + subchannel);
                
                switch (subchannel) {
                    case "enable-premium":
                        handleEnablePremium(in);
                        break;
                    case "request-enable-premium":
                        handleRequestEnablePremium(in);
                        break;
                    case "disable-premium":
                        handleDisablePremium(in);
                        break;
                    default:
                        logger.debug("[Premium] Unknown subchannel: " + subchannel);
                }
            }
        } catch (Exception e) {
            logger.error("[PluginMessage] Error processing message from " + channel + ": " + e.getMessage());
        }
    }
    
    private void handleEnablePremium(DataInputStream in) throws Exception {
        String username = in.readUTF();
        String uuidString = in.readUTF();
        UUID mojangUuid = UUID.fromString(uuidString);
        
        // Store in Velocity's cache
        cacheManager.markAsPremium(username, mojangUuid);
        
        // Store in Velocity's local SQLite database
        if (premiumManager != null) {
            premiumManager.setPremium(username, mojangUuid, true).join();
            logger.info("[Premium] Saved to local DB: " + username + " (UUID: " + mojangUuid + ")");
        } else {
            logger.warn("[Premium] premiumManager is null, data only in cache");
        }
    }
    
    private void handleRequestEnablePremium(DataInputStream in) throws Exception {
        String username = in.readUTF();
        logger.info("[Premium] Received proxy enable request for " + username);

        if (premiumManager == null) {
            logger.error("[Premium] premiumManager is not initialized; cannot process request-enable-premium");
            return;
        }

        premiumManager.enablePremium(username).whenComplete((result, ex) -> {
            if (ex != null) {
                logger.error("[Premium] Failed to enable premium for " + username + ": " + ex.getMessage());
            } else {
                logger.info("[Premium] Proxy premium enabled for " + username);
            }
        });
    }

    private void handleDisablePremium(DataInputStream in) throws Exception {
        String username = in.readUTF();
        
        cacheManager.clearPremium(username);
        
        // Remove from Velocity's local SQLite database
        if (premiumManager != null) {
            premiumManager.setPremium(username, null, false).join();
            logger.info("[Premium] Removed from local DB: " + username);
        }
    }
    
    /**
     * Handle ping from backend to verify proxy plugin is installed
     * Responds with pong to confirm CraftersLogin is running on proxy
     */
    private void handleBackendPing(DataInputStream in, PluginMessageEvent event) throws Exception {
        String uuidString = in.readUTF();
        String playerName = in.readUTF();
        UUID uuid = UUID.fromString(uuidString);
        
        logger.info("[Verify] Received ping from backend for player: " + playerName + " (" + uuid + ")");
        
        // Find the player and send pong response back to backend
        Optional<Player> playerOpt = server.getPlayer(uuid);
        if (playerOpt.isPresent()) {
            Player player = playerOpt.get();
            
            // Send pong response through the same channel
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream out = new DataOutputStream(baos);
            out.writeUTF("pong");
            out.writeUTF(uuidString);
            out.writeUTF(playerName);
            
            // Send the response back to the backend server via verify channel
            player.getCurrentServer().ifPresent(serverConnection -> {
                serverConnection.sendPluginMessage(verifyChannel, baos.toByteArray());
                logger.info("[Verify] Sent pong to backend for " + playerName + " - CraftersLogin proxy plugin verified");
            });
        } else {
            logger.warn("[Verify] Player not found for ping response: " + playerName);
        }
    }
}
