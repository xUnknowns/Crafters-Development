package com.craftersstaff.proxy.velocity;

import com.craftersstaff.proxy.shared.ProxyCommandBridge;
import com.craftersstaff.proxy.shared.StaffCommands;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.velocitypowered.api.command.BrigadierCommand;
import com.velocitypowered.api.command.CommandManager;
import com.velocitypowered.api.command.CommandMeta;
import com.velocitypowered.api.command.CommandSource;
import com.velocitypowered.api.proxy.Player;
import com.velocitypowered.api.proxy.ProxyServer;
import net.kyori.adventure.text.Component;

import java.util.UUID;

/**
 * Registers the network-wide staff commands on Velocity.
 *
 * <p>Brigadier is what gives the proxy its tab completion: the {@code suggests} callback asks the
 * bridge for the players of <em>every</em> backend, so a staff member types {@code /freeze} and sees
 * the whole network, not only the players standing next to them.</p>
 */
public final class VelocityCommands {

    private static final String TARGET = "target";
    private static final String OPTION = "option";

    private VelocityCommands() {
        throw new AssertionError("No instances.");
    }

    public static void register(ProxyServer server, Object plugin, ProxyCommandBridge bridge) {
        CommandManager manager = server.getCommandManager();
        for (StaffCommands.Definition definition : StaffCommands.ALL) {
            manager.register(meta(manager, plugin, definition), new BrigadierCommand(node(bridge, definition)));
        }
    }

    private static CommandMeta meta(CommandManager manager, Object plugin, StaffCommands.Definition definition) {
        return manager.metaBuilder(definition.name())
                .aliases(definition.aliases().toArray(new String[0]))
                .plugin(plugin)
                .build();
    }

    private static LiteralArgumentBuilder<CommandSource> node(ProxyCommandBridge bridge,
                                                              StaffCommands.Definition definition) {
        LiteralArgumentBuilder<CommandSource> root = LiteralArgumentBuilder.<CommandSource>literal(definition.name())
                .executes(context -> run(definition, bridge, context.getSource(), new String[0]));

        if (definition.wantsPlayer()) {
            root.then(RequiredArgumentBuilder.<CommandSource, String>argument(TARGET, StringArgumentType.word())
                    .suggests((context, builder) -> {
                        for (String name : bridge.suggestPlayers(builder.getRemaining())) {
                            builder.suggest(name);
                        }
                        return builder.buildFuture();
                    })
                    .executes(context -> run(definition, bridge, context.getSource(),
                            new String[]{StringArgumentType.getString(context, TARGET)})));
        }

        if ("craftersstaff".equals(definition.name())) {
            root.then(RequiredArgumentBuilder.<CommandSource, String>argument(OPTION, StringArgumentType.word())
                    .suggests((context, builder) -> {
                        for (String option : bridge.suggestRoot(builder.getRemaining())) {
                            builder.suggest(option);
                        }
                        return builder.buildFuture();
                    })
                    .executes(context -> run(definition, bridge, context.getSource(),
                            new String[]{StringArgumentType.getString(context, OPTION)})));
        }

        return root;
    }

    private static int run(StaffCommands.Definition definition, ProxyCommandBridge bridge,
                           CommandSource source, String[] args) {
        if (!source.hasPermission(definition.permission())) {
            source.sendMessage(Component.text("You do not have permission to use this command."));
            return 0;
        }
        if (!(source instanceof Player player)) {
            source.sendMessage(Component.text("This command can only be run by a player."));
            return 0;
        }
        UUID executor = player.getUniqueId();
        bridge.execute(definition, executor, player.getUsername(), args);
        return 1;
    }
}
