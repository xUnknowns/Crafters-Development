package com.craftersstaff.plugin.network;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.plugin.utils.EnvironmentDetector;
import com.google.inject.Inject;
import com.google.inject.Singleton;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.concurrent.CompletableFuture;

/**
 * Namespaced CraftersStaff proxy-backend messenger, gated behind CraftersGate verification.
 */
@Singleton
public class ModernMessenger implements StaffMessenger {

    public static final String CHANNEL = "craftersstaff:main";

    private final JavaPlugin plugin;

    @Inject
    public ModernMessenger(JavaPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public CompletableFuture<Void> sendStaffModeUpdate(Player player, boolean inStaffMode) {
        if (player == null || !EnvironmentDetector.isProxyDetected()) {
            return CompletableFuture.completedFuture(null);
        }
        if (plugin instanceof CraftersStaffPlugin staffPlugin) {
            Runnable task = () -> {
                if (staffPlugin.getStaffGate() == null) {
                    return;
                }
                if (staffPlugin.getStaffNetworkMessageListener() != null) {
                    staffPlugin.getStaffNetworkMessageListener().sendStaffModeUpdate(player, inStaffMode);
                }
            };
            if (Bukkit.isPrimaryThread()) {
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletableFuture<Void> sendStaffBroadcast(String permission, String message, boolean includeServerName) {
        if (message == null || message.isEmpty() || !EnvironmentDetector.isProxyDetected()) {
            return CompletableFuture.completedFuture(null);
        }
        if (plugin instanceof CraftersStaffPlugin staffPlugin) {
            Runnable task = () -> {
                if (staffPlugin.getStaffGate() == null) {
                    return;
                }
                if (staffPlugin.getStaffNetworkMessageListener() != null) {
                    staffPlugin.getStaffNetworkMessageListener().sendStaffBroadcast(permission, message, false);
                }
            };
            if (Bukkit.isPrimaryThread()) {
                task.run();
            } else {
                Bukkit.getScheduler().runTask(plugin, task);
            }
        }
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public void registerChannels() {
        plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
        ConsoleUtil.phase(plugin, "Channels", CHANNEL + " registered (CraftersGate-verified proxy bus)");
    }

    @Override
    public void unregisterChannels() {
        plugin.getServer().getMessenger().unregisterOutgoingPluginChannel(plugin, CHANNEL);
    }
}
