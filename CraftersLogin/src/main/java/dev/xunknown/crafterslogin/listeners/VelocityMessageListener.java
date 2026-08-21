package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.entity.Player;
import org.bukkit.plugin.messaging.PluginMessageListener;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.UUID;

/**
 * Receives plugin messages from Velocity proxy
 * Channel: crafterslogin:premium
 * 
 * Message format: "premium-auth" + UUID
 */
public class VelocityMessageListener implements PluginMessageListener {
    private final CraftersLogin plugin;

    public VelocityMessageListener(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    @Override
    public void onPluginMessageReceived(String channel, Player player, byte[] message) {
        if (!channel.equals("crafterslogin:premium")) {
            return;
        }

        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(message));
            String subchannel = in.readUTF();

            if (subchannel.equals("premium-auth")) {
                String uuidString = in.readUTF();
                UUID uuid = UUID.fromString(uuidString);
                
                // Mark this player as premium authenticated
                plugin.markPremiumAuthenticated(uuid);
                plugin.getLogger().info("[Premium] Received auth from Velocity for " + uuid);
            }
        } catch (Exception e) {
            plugin.getLogger().warning("[Premium] Error processing message: " + e.getMessage());
        }
    }
}
