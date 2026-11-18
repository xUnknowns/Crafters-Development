package com.craftersstaff.plugin.network;

import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.google.common.io.ByteArrayDataOutput;
import com.google.common.io.ByteStreams;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.CompletableFuture;

@Singleton
public class LegacyMessenger implements StaffMessenger {

    private final JavaPlugin plugin;
    // BungeeCord uses plain string channel instead of strict NamespacedKey
    private final String LEGACY_CHANNEL = "BungeeCord";
    private final String SUB_CHANNEL = "CraftersStaff";

    @Inject
    public LegacyMessenger(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public CompletableFuture<Void> sendStaffModeUpdate(Player player, boolean inStaffMode) {
        return CompletableFuture.runAsync(() -> {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Forward"); // BungeeCord Forward target
            out.writeUTF("ALL");
            out.writeUTF(SUB_CHANNEL);
            
            // Subchannel data
            ByteArrayDataOutput msgbytes = ByteStreams.newDataOutput();
            msgbytes.writeUTF("StaffModeUpdate");
            msgbytes.writeUTF(player.getUniqueId().toString());
            msgbytes.writeBoolean(inStaffMode);

            out.writeShort(msgbytes.toByteArray().length);
            out.write(msgbytes.toByteArray());

            player.sendPluginMessage(plugin, LEGACY_CHANNEL, out.toByteArray());
        });
    }

    @Override
    public CompletableFuture<Void> sendStaffBroadcast(String permission, String message, boolean includeServerName) {
        return CompletableFuture.runAsync(() -> {
            ByteArrayDataOutput out = ByteStreams.newDataOutput();
            out.writeUTF("Forward");
            out.writeUTF("ALL");
            out.writeUTF(SUB_CHANNEL);
            
            ByteArrayDataOutput msgbytes = ByteStreams.newDataOutput();
            msgbytes.writeUTF("StaffBroadcast");
            msgbytes.writeUTF(permission);
            msgbytes.writeUTF(message);
            msgbytes.writeBoolean(includeServerName);
            
            out.writeShort(msgbytes.toByteArray().length);
            out.write(msgbytes.toByteArray());
            
            org.bukkit.Bukkit.getOnlinePlayers().stream().findFirst().ifPresent(p -> {
                p.sendPluginMessage(plugin, LEGACY_CHANNEL, out.toByteArray());
            });
        });
    }

    @Override
    public void registerChannels() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, LEGACY_CHANNEL);
        ConsoleUtil.info(plugin, "Legacy BungeeCord channel open for staff broadcasts.");
    }

    @Override
    public void unregisterChannels() {
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, LEGACY_CHANNEL);
    }
}
