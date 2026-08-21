package dev.xunknown.crafterslogin.managers;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * AFKManager — Tracks staff activity and expires sessions if they are AFK for too long.
 */
public class AFKManager implements Listener {

    private final CraftersLogin plugin;
    private final Map<UUID, Long> lastActivity = new ConcurrentHashMap<>();

    public AFKManager(CraftersLogin plugin) {
        this.plugin = plugin;
        startAFKTask();
    }

    private void startAFKTask() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (!plugin.getConfig().getBoolean("staff-security.afk-timeout.enabled", true)) {
                return;
            }

            int timeoutMinutes = plugin.getConfig().getInt("staff-security.afk-timeout.minutes", 10);
            long timeoutMillis = timeoutMinutes * 60L * 1000L;
            long now = System.currentTimeMillis();

            for (Player player : Bukkit.getOnlinePlayers()) {
                UUID uuid = player.getUniqueId();
                if (!player.hasPermission("crafterslogin.staff.security")) continue;
                if (!plugin.isAuthenticated(uuid)) continue;

                long lastAct = lastActivity.getOrDefault(uuid, now);
                if (now - lastAct > timeoutMillis) {
                    // Kick player due to inactivity
                    plugin.removeAuthenticated(uuid);
                    plugin.getSessionManager().removeSession(uuid);
                    lastActivity.remove(uuid);
                    
                    String kickMsg = plugin.getMessageManager().getMessageNoPrefix("security.afk-kick");
                    player.kickPlayer(kickMsg);
                    plugin.getLogger().info("[Staff Security] Kicked " + player.getName() + " for being AFK.");
                }
            }
        }, 20L * 60L, 20L * 60L); // Check every minute
    }

    private void updateActivity(Player player) {
        if (player.hasPermission("crafterslogin.staff.security")) {
            lastActivity.put(player.getUniqueId(), System.currentTimeMillis());
        }
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        // Only update if they actually moved blocks (not just head rotation)
        if (event.getFrom().getBlockX() != event.getTo().getBlockX() ||
            event.getFrom().getBlockY() != event.getTo().getBlockY() ||
            event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
            updateActivity(event.getPlayer());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        updateActivity(event.getPlayer());
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        updateActivity(event.getPlayer());
    }

    @EventHandler
    public void onCommand(PlayerCommandPreprocessEvent event) {
        updateActivity(event.getPlayer());
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastActivity.remove(event.getPlayer().getUniqueId());
    }
}
