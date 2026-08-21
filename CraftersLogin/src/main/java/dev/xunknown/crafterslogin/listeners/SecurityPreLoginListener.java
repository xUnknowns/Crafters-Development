package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.services.IPSecurityService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;

import com.google.inject.Inject;

public class SecurityPreLoginListener implements Listener {

    private final CraftersLogin plugin;
    private final IPSecurityService ipSecurityService;

    @Inject
    public SecurityPreLoginListener(CraftersLogin plugin, IPSecurityService ipSecurityService) {
        this.plugin = plugin;
        this.ipSecurityService = ipSecurityService;
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onAsyncPlayerPreLogin(AsyncPlayerPreLoginEvent event) {
        // Run checks ONLY if at least one service is enabled
        if (!ipSecurityService.isVpnEnabled() && !ipSecurityService.isGeoEnabled()) {
            return;
        }

        String ip = event.getAddress().getHostAddress();

        // Localhost/loopback bypass
        if (ip.equals("127.0.0.1") || ip.equals("0:0:0:0:0:0:0:1") || ip.startsWith("192.168.") || ip.startsWith("10.")) {
            return;
        }

        // Perform synchronous HTTP check (safe because we are inside an Async event)
        IPSecurityService.IPCheckResult result = ipSecurityService.checkIP(ip);

        if (!result.allowed) {
            String coloredMessage = result.kickMessage.replace('&', '§');
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, coloredMessage);
            
            // Optionally notify discord
            if (plugin.getDiscordService() != null && plugin.getConfig().getBoolean("discord.events.failed-login", true)) {
                plugin.getDiscordService().sendMessage(
                    "🛡️ Blocked Connection", 
                    "**Player:** " + event.getName() + "\n**IP:** ||" + ip + "||\n**Reason:** " + result.reason,
                    0xFFA500 // Orange
                );
            }
        }
    }
}
