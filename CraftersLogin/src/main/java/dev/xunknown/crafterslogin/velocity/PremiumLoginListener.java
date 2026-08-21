package dev.xunknown.crafterslogin.velocity;

import com.velocitypowered.api.event.Subscribe;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.connection.PreLoginEvent;
import com.velocitypowered.api.event.player.ServerConnectedEvent;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.messages.ChannelIdentifier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.concurrent.TimeUnit;

/**
 * Handles premium player login on Velocity
 * Forces online-mode for premium users
 */
public class PremiumLoginListener {

    private final PremiumManager premiumManager;
    private final PremiumCacheManager cacheManager;
    private final Logger logger;
    private final ChannelIdentifier premiumChannel;
    private final java.util.Map<String, Object> messages;

    public PremiumLoginListener(PremiumManager premiumManager, PremiumCacheManager cacheManager,
                                 MojangAPI mojangAPI, Logger logger, ChannelIdentifier premiumChannel,
                                 java.util.Map<String, Object> messages) {
        this.premiumManager = premiumManager;
        this.cacheManager = cacheManager;
        this.logger = logger;
        this.premiumChannel = premiumChannel;
        this.messages = messages;
    }

    @Subscribe
    public void onPreLogin(PreLoginEvent event) {
        String username = event.getUsername();

        if (premiumManager == null) {
            logger.debug("[PreLogin] " + username + " - no database, skipping premium check");
            return;
        }

        try {
            boolean isPremiumEnabled = premiumManager.isPremiumEnabled(username)
                .orTimeout(5, TimeUnit.SECONDS)
                .join();

            logger.info("[PreLogin] {} → isPremiumEnabled from DB: {}", username, isPremiumEnabled);

            if (isPremiumEnabled) {
                logger.info("[PreLogin] ✅ PREMIUM DETECTED - Forcing online-mode authentication for {}", username);

                cacheManager.markAsPremium(username, null);
                event.setResult(PreLoginEvent.PreLoginComponentResult.forceOnlineMode());
            } else {
                logger.debug("[PreLogin] {} → not premium in DB, allowing password authentication", username);
            }
        } catch (Exception e) {
            logger.error("[PreLogin] Error checking premium status for {}", username, e);
        }
    }

    @Subscribe
    public void onLogin(LoginEvent event) {
        Player player = event.getPlayer();
        String username = player.getUsername();

        try {
            if (premiumManager == null) {
                logger.debug("[Login] " + username + " - no database, allowing normal login");
                return;
            }

            boolean isPremiumEnabled = premiumManager.isPremiumEnabled(username).join();

            if (isPremiumEnabled) {
                if (player.isOnlineMode()) {
                    logger.info("[Login] {} authenticated as PREMIUM (UUID: {})", username, player.getUniqueId());
                    cacheManager.markAsPremium(username, player.getUniqueId());
                } else {
                    logger.warn("[Login] {} is premium but NOT in online-mode! Disconnecting.", username);
                    player.disconnect(deserialize(getMessage("proxy.premium.auth-failed", "")));
                }
            } else {
                logger.debug("[Login] {} - non-premium player", username);
            }
        } catch (Exception e) {
            logger.error("[Login] Error in login handler for {}", username, e);
        }
    }

    private String getMessage(String path, String defaultValue) {
        Object current = messages;
        for (String part : path.split("\\.")) {
            if (current instanceof java.util.Map) {
                current = ((java.util.Map<?, ?>) current).get(part);
            } else {
                return defaultValue;
            }
            if (current == null) {
                return defaultValue;
            }
        }
        return current.toString();
    }

    private Component deserialize(String message) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(message);
    }

    @Subscribe
    public void onServerConnected(ServerConnectedEvent event) {
        Player player = event.getPlayer();
        if (player.isOnlineMode()) {
            try {
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                DataOutputStream out = new DataOutputStream(baos);
                out.writeUTF("premium-auth");
                out.writeUTF(player.getUniqueId().toString());

                event.getServer().sendPluginMessage(premiumChannel, baos.toByteArray());
                logger.debug("[Premium] Notified backend about premium auth for " + player.getUsername());
            } catch (Exception e) {
                logger.error("[Premium] Error sending plugin message", e);
            }
        }
    }
}
