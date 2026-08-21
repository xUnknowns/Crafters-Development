package dev.xunknown.crafterslogin.commands;

import dev.xunknown.crafterslogin.CraftersLogin;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class CraftersLoginTabCompleter implements TabCompleter {
    private final List<String> subCommands = Arrays.asList(
        "help", "reload", "version", "info", "accounts", "forcelogin", "forcelogout",
        "changepass", "unregister", "delete", "dupeip", "purge", "spawn", "migratedb", "import"
    );
    private final List<String> spawnSubCommands = Arrays.asList(
        "set", "unset", "teleport", "list"
    );
    private final List<String> spawnTypes = Arrays.asList(
        "auth", "firstjoin", "join", "register", "respawn"
    );

    public CraftersLoginTabCompleter(CraftersLogin plugin) {
        // plugin reference not needed; tab completion uses Bukkit.getOnlinePlayers() directly
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission("crafterslogin.admin")) {
            return new ArrayList<>();
        }

        // /cl <subcommand>
        if (args.length == 1) {
            String partial = args[0].toLowerCase();
            return subCommands.stream()
                .filter(cmd -> cmd.toLowerCase().startsWith(partial))
                .sorted()
                .collect(Collectors.toList());
        }

        // /cl <subcommand> <argument>
        if (args.length == 2) {
            String subCommand = args[0].toLowerCase();
            String partial = args[1].toLowerCase();

            switch (subCommand) {
                case "info":
                case "forcelogin":
                case "forcelogout":
                case "changepass":
                case "unregister":
                case "delete":
                    return getOnlinePlayerNames(partial);
                case "spawn":
                    return spawnSubCommands.stream()
                        .filter(s -> s.toLowerCase().startsWith(partial))
                        .sorted()
                        .collect(Collectors.toList());
                case "dupeip":
                    return getOnlinePlayerNames(partial);
                case "purge":
                    // Suggest common day values
                    return Arrays.asList("30", "60", "90", "180", "365").stream()
                        .filter(s -> s.startsWith(partial))
                        .collect(Collectors.toList());
                case "migratedb":
                    return Arrays.asList("status").stream()
                        .filter(s -> s.startsWith(partial))
                        .collect(Collectors.toList());
                case "import":
                    return Arrays.asList("authme", "nlogin").stream()
                        .filter(s -> s.toLowerCase().startsWith(partial))
                        .collect(Collectors.toList());
                default:
                    return new ArrayList<>();
            }
        }

        // /cl spawn <action> <type>
        if (args.length == 3 && args[0].equalsIgnoreCase("spawn")) {
            String subAction = args[1].toLowerCase();
            String partial = args[2].toLowerCase();
            if (subAction.equals("set") || subAction.equals("unset") || subAction.equals("teleport")) {
                return spawnTypes.stream()
                    .filter(s -> s.toLowerCase().startsWith(partial))
                    .sorted()
                    .collect(Collectors.toList());
            }
            return new ArrayList<>();
        }

        return new ArrayList<>();
    }

    private List<String> getOnlinePlayerNames(String prefix) {
        return Bukkit.getOnlinePlayers().stream()
            .map(p -> p.getName())
            .filter(name -> name.toLowerCase().startsWith(prefix.toLowerCase()))
            .collect(Collectors.toList());
    }
}
