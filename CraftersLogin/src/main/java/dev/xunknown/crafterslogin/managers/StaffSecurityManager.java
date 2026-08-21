package dev.xunknown.crafterslogin.managers;

import com.google.inject.Inject;
import com.google.inject.Singleton;
import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.models.PlayerAccount;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Singleton
public class StaffSecurityManager {

    private final CraftersLogin plugin;
    private final Map<UUID, Boolean> frozenStaff = new ConcurrentHashMap<>();
    private final Map<UUID, AtomicInteger> failedAttempts = new ConcurrentHashMap<>();

    @Inject
    public StaffSecurityManager(CraftersLogin plugin) {
        this.plugin = plugin;
    }

    public void checkStaffSecurity(Player player, PlayerAccount account, String currentIp) {
        if (!plugin.getConfig().getBoolean("staff-security.enabled", true)) return;

        // Exempt premium players
        if (account.isPremium()) return;

        // Exempt players without staff security permission
        if (!player.hasPermission("crafterslogin.staff.security")) return;

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            boolean kick = false;
            String kickMessage = "";

            if (plugin.getConfig().getBoolean("staff-security.geoip.enabled", true)) {
                java.util.List<String> allowedCountries = plugin.getConfig().getStringList("staff-security.geoip.allowed-countries");
                if (!allowedCountries.isEmpty()) {
                    String country = plugin.getIpSecurityService().getCountryCode(currentIp);
                    if (country != null) {
                        boolean allowed = false;
                        for (String c : allowedCountries) {
                            if (c.equalsIgnoreCase(country)) {
                                allowed = true;
                                break;
                            }
                        }
                        if (!allowed) {
                            kick = true;
                            kickMessage = plugin.getMessageManager().getMessageNoPrefix("security.ip-country-blocked");
                        }
                    }
                }
            }

            if (!kick && plugin.getConfig().getBoolean("staff-security.geoip.strict-ip-lock", false)) {
                String lastIp = account.getLastIp();
                if (lastIp != null && !lastIp.equals(currentIp)) {
                    kick = true;
                    kickMessage = plugin.getMessageManager().getMessageNoPrefix("security.ip-strict-blocked");
                }
            }

            if (kick) {
                String finalMsg = kickMessage;
                Bukkit.getScheduler().runTask(plugin, () -> {
                    player.kickPlayer(finalMsg);
                });
                return;
            }

            String answer = account.getSecretAnswer();

            if (answer == null || answer.isEmpty()) {
                if (plugin.getConfig().getBoolean("staff-security.force-secret-answer", true)) {
                    // Need to set up secret answer
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        frozenStaff.put(player.getUniqueId(), true); // true = needs setup
                        player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("staff-security.set-answer-prompt"));
                    });
                }
                return;
            }

            // Check if IP changed
            if (plugin.getConfig().getBoolean("staff-security.check-ip-change", true)) {
                String lastIp = account.getLastIp();
                if (lastIp != null && !lastIp.equals(currentIp)) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        frozenStaff.put(player.getUniqueId(), false); // false = needs verification
                        player.sendMessage(plugin.getMessageManager().getMessageNoPrefix("staff-security.ip-changed-challenge"));
                    });
                }
            }
        });
    }

    public boolean isFrozen(UUID uuid) {
        return frozenStaff.containsKey(uuid);
    }

    public boolean needsSetup(UUID uuid) {
        return frozenStaff.getOrDefault(uuid, false);
    }

    public void clearFrozen(UUID uuid) {
        frozenStaff.remove(uuid);
        failedAttempts.remove(uuid);
    }

    public void recordFailedAttempt(Player player) {
        AtomicInteger attempts = failedAttempts.computeIfAbsent(player.getUniqueId(), k -> new AtomicInteger(0));
        if (attempts.incrementAndGet() >= 3) {
            Bukkit.getScheduler().runTask(plugin, () -> {
                player.kickPlayer(plugin.getMessageManager().getMessageNoPrefix("staff-security.answer-wrong"));
            });
        }
    }
}
