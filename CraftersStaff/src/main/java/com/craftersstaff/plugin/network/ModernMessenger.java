package com.craftersstaff.plugin.network;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.CompletableFuture;

@Singleton
public class ModernMessenger implements StaffMessenger {

    private final JavaPlugin plugin;
    // Velocity/Adventure strictly requires namespaces with this format
    private final String MODERN_CHANNEL = "craftersstaff:main";

    @Inject
    public ModernMessenger(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public CompletableFuture<Void> sendStaffModeUpdate(Player player, boolean inStaffMode) {
        return CompletableFuture.runAsync(() -> {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("StaffModeUpdate");
            out.writeUTF(player.getUniqueId().toString());
            out.writeBoolean(inStaffMode);
            // Cryptographic token validation can be appended here
            out.writeUTF("SECURE_TOKEN_PLACEHOLDER");
            
            // Bukkit API calls must be synchronous, but dispatching packets is safe
            player.sendPluginMessage(plugin, MODERN_CHANNEL, out.toByteArray());
        });
    }

    @Override
    public CompletableFuture<Void> sendStaffBroadcast(String permission, String message, boolean includeServerName) {
        return CompletableFuture.runAsync(() -> {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("StaffBroadcast");
            out.writeUTF(permission);
            out.writeUTF(message);
            out.writeBoolean(includeServerName);
            
            // Dispatch via first online player (as Bukkit requires a sender)
            org.bukkit.Bukkit.getOnlinePlayers().stream().findFirst().ifPresent(p -> {
                p.sendPluginMessage(plugin, MODERN_CHANNEL, out.toByteArray());
            });
        });
    }

    @Override
    public void registerChannels() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, MODERN_CHANNEL);
        plugin.getLogger().info("Modern Channel Registrar (Velocity Namespace) inicializado: " + MODERN_CHANNEL);
    }

    @Override
    public void unregisterChannels() {
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, MODERN_CHANNEL);
    }
}
