package dev.xunknown.crafterslogin.velocity;

import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.proxy.Player;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.slf4j.Logger;

import java.util.Map;
import java.util.Optional;

/**
 * /premium command for Velocity proxy
 * Players use this to enable premium auto-login
 * Console can use /premium disable <player>
 */
public class PremiumCommand implements SimpleCommand {
    private final PremiumManager premiumManager;
    private final Logger logger;
    private final com.velocitypowered.api.proxy.ProxyServer server;
    private final Map<String, Object> messages;

    public PremiumCommand(PremiumManager premiumManager, Logger logger,
                          com.velocitypowered.api.proxy.ProxyServer server,
                          Map<String, Object> messages) {
        this.premiumManager = premiumManager;
        this.logger = logger;
        this.server = server;
        this.messages = messages;
    }

    @Override
    public void execute(Invocation invocation) {
        CommandSource source = invocation.source();
        String[] args = invocation.arguments();

        // Console command: /premium disable <player>
        if (args.length >= 2 && args[0].equalsIgnoreCase("disable") && !(source instanceof Player)) {
            handleDisable(source, args[1]);
            return;
        }

        // Player command: /premium
        if (!(source instanceof Player player)) {
            source.sendMessage(msg("premium.command.help-header"));
            source.sendMessage(msg("premium.command.help-enable"));
            source.sendMessage(msg("premium.command.help-disable"));
            return;
        }

        premiumManager.isPremiumEnabled(player.getUsername()).thenAccept(isPremium -> {
            if (isPremium) {
                player.sendMessage(msg("premium.command.already-enabled"));
                player.sendMessage(msg("premium.command.reconnect-official"));
                return;
            }

            player.sendMessage(msg("premium.command.verifying"));

            premiumManager.enablePremium(player.getUsername()).thenAccept(success -> {
                if (success) {
                    player.sendMessage(msg("premium.command.enabled"));
                    player.sendMessage(msg("premium.command.enabled-detail"));
                    player.sendMessage(msg("premium.command.enabled-auto-login"));
                    logger.info("[Premium] " + player.getUsername() + " activated premium mode");
                } else {
                    player.sendMessage(msg("premium.command.enable-failed"));
                    player.sendMessage(msg("premium.command.enable-failed-detail"));
                }
            });
        });
    }

    private void handleDisable(CommandSource source, String targetName) {
        premiumManager.disablePremium(targetName).thenAccept(success -> {
            if (success) {
                source.sendMessage(msg("premium.command.disable-success")
                        .replaceText(builder -> builder.matchLiteral("{player}").replacement(targetName)));

                Optional<Player> target = server.getPlayer(targetName);
                target.ifPresent(player -> player.disconnect(msg("premium.command.disable-kick")));

                logger.info("[Premium] Console disabled premium for " + targetName);
            } else {
                source.sendMessage(msg("premium.command.disable-failed")
                        .replaceText(builder -> builder.matchLiteral("{player}").replacement(targetName)));
            }
        });
    }

    private String getMessage(String path, String defaultValue) {
        Object current = messages;
        for (String part : path.split("\\.")) {
            if (current instanceof Map) {
                current = ((Map<?, ?>) current).get(part);
            } else {
                return defaultValue;
            }
            if (current == null) {
                return defaultValue;
            }
        }
        return current.toString();
    }

    private Component msg(String path) {
        return LegacyComponentSerializer.legacyAmpersand().deserialize(getMessage(path, ""));
    }
}
