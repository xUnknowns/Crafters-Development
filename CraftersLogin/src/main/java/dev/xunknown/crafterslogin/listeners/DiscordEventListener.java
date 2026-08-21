package dev.xunknown.crafterslogin.listeners;

import dev.xunknown.crafterslogin.CraftersLogin;
import dev.xunknown.crafterslogin.api.events.PlayerFailedLoginEvent;
import dev.xunknown.crafterslogin.api.events.PlayerLoginSuccessEvent;
import dev.xunknown.crafterslogin.api.events.PlayerRegisterEvent;
import dev.xunknown.crafterslogin.services.DiscordWebhookService;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

public class DiscordEventListener implements Listener {

    private final DiscordWebhookService discordService;
    private final CraftersLogin plugin;

    public DiscordEventListener(CraftersLogin plugin, DiscordWebhookService discordService) {
        this.plugin = plugin;
        this.discordService = discordService;
    }

    @EventHandler
    public void onPlayerRegister(PlayerRegisterEvent event) {
        if (!plugin.getConfig().getBoolean("discord.events.register", true)) return;

        String playerName = event.getPlayer().getName();
        String ip = event.getPlayer().getAddress() != null ? event.getPlayer().getAddress().getAddress().getHostAddress() : "Unknown IP";

        discordService.sendMessage(
                "🆕 New Player Registered",
                "**Player:** " + playerName + "\n**IP:** ||" + ip + "||", // IP hidden with spoilers
                0x00FF00 // Green
        );
    }

    @EventHandler
    public void onPlayerLoginSuccess(PlayerLoginSuccessEvent event) {
        if (!plugin.getConfig().getBoolean("discord.events.login", false)) return; // Usually false to avoid spam

        String playerName = event.getPlayer().getName();
        String method = event.isPremiumAuth() ? "Premium/AutoLogin" : "Password";

        discordService.sendMessage(
                "✅ Player Logged In",
                "**Player:** " + playerName + "\n**Method:** " + method,
                0x00AAFF // Blue
        );
    }

    @EventHandler
    public void onPlayerFailedLogin(PlayerFailedLoginEvent event) {
        if (!plugin.getConfig().getBoolean("discord.events.failed-login", true)) return;

        String playerName = event.getPlayer().getName();
        String ip = event.getPlayer().getAddress() != null ? event.getPlayer().getAddress().getAddress().getHostAddress() : "Unknown IP";

        discordService.sendMessage(
                "⚠️ Failed Login Attempt",
                "**Player:** " + playerName + "\n**IP:** ||" + ip + "||\n*Incorrect password entered.*",
                0xFF0000 // Red
        );
    }
}
