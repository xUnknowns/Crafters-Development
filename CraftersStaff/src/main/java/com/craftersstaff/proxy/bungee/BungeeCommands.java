package com.craftersstaff.proxy.bungee;

import com.craftersstaff.proxy.shared.ProxyCommandBridge;
import com.craftersstaff.proxy.shared.StaffCommands;
import net.md_5.bungee.api.CommandSender;
import net.md_5.bungee.api.chat.TextComponent;
import net.md_5.bungee.api.connection.ProxiedPlayer;
import net.md_5.bungee.api.plugin.Command;
import net.md_5.bungee.api.plugin.Plugin;
import net.md_5.bungee.api.plugin.TabExecutor;

import java.util.List;

/**
 * Registers the network-wide staff commands on BungeeCord.
 *
 * <p>BungeeCord has no brigadier: {@link TabExecutor#onTabComplete} receives the raw arguments
 * and returns the candidates, so the completion comes from the same bridge call Velocity uses.</p>
 */
public final class BungeeCommands {

    private BungeeCommands() {
        throw new AssertionError("No instances.");
    }

    public static void register(Plugin plugin, ProxyCommandBridge bridge) {
        for (StaffCommands.Definition definition : StaffCommands.ALL) {
            plugin.getProxy().getPluginManager().registerCommand(plugin, new ProxyCommand(definition, bridge));
        }
    }

    private static final class ProxyCommand extends Command implements TabExecutor {

        private final StaffCommands.Definition definition;
        private final ProxyCommandBridge bridge;

        private ProxyCommand(StaffCommands.Definition definition, ProxyCommandBridge bridge) {
            super(definition.name(), definition.permission(), definition.aliases().toArray(new String[0]));
            this.definition = definition;
            this.bridge = bridge;
        }

        @Override
        public void execute(CommandSender sender, String[] args) {
            if (!sender.hasPermission(definition.permission())) {
                sender.sendMessage(new TextComponent("You do not have permission to use this command."));
                return;
            }
            if (!(sender instanceof ProxiedPlayer player)) {
                sender.sendMessage(new TextComponent("This command can only be run by a player."));
                return;
            }
            bridge.execute(definition, player.getUniqueId(), player.getName(), args);
        }

        @Override
        public Iterable<String> onTabComplete(CommandSender sender, String[] args) {
            if (!definition.wantsPlayer() || args.length != 1) {
                return List.of();
            }
            return bridge.suggestPlayers(args[0]);
        }
    }
}
