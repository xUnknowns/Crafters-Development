package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.configuration.file.YamlConfiguration;
import dev.xunknown.craftersban.CraftersBan;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class CraftersBanTabCompleter implements TabCompleter {

    private static final List<String> DEFAULT_DURATIONS = Arrays.asList(
        "30s", "1m", "5m", "30m", "1h", "6h", "12h", "1d", "3d", "7d", "14d", "30d", "perm"
    );

    private static final List<String> ADMIN_SUBCMDS = Arrays.asList(
        "reload", "help", "info", "version", "import", "reset-database"
    );

    private static final List<String> DURATION_COMMANDS = Arrays.asList(
        "ban", "ipban", "mute", "ipmute", "tempban", "tempmute", "tempwarn"
    );

    private static final List<String> PLAYER_ARG_COMMANDS = Arrays.asList(
        "ban", "ipban", "mute", "ipmute", "kick", "warn",
        "tempban", "tempmute", "tempwarn",
        "unban", "unmute", "unwarn",
        "checkban", "checkmute", "checkwarn",
        "history", "alts", "geoip", "lastuuid"
    );

    private final CraftersBan plugin;

    
    @Inject
    public CraftersBanTabCompleter(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase();
        String current = args.length > 0 ? args[args.length - 1] : "";

        if (!hasCommandPermission(sender, cmd)) {
            return Collections.emptyList();
        }

        if (cmd.equals("craftersban") || cmd.equals("craftersbanadmin")) {
            if (args.length == 1) {
                List<String> allowedSubCmds = new ArrayList<>();
                for (String sub : ADMIN_SUBCMDS) {
                    if (sub.equals("help") || sub.equals("version")) {
                        if (sender.hasPermission("craftersban.admin.help") || sender.hasPermission("craftersban.admin")) allowedSubCmds.add(sub);
                    } else if (sub.equals("reset-database")) {
                        if (sender.hasPermission("craftersban.admin.reset") || sender.hasPermission("craftersban.admin")) allowedSubCmds.add(sub);
                    } else {
                        if (sender.hasPermission("craftersban.admin." + sub) || sender.hasPermission("craftersban.admin")) allowedSubCmds.add(sub);
                    }
                }
                return filter(allowedSubCmds, current);
            }
            if (args.length == 2 && args[0].equalsIgnoreCase("reset-database")) {
                if (sender.hasPermission("craftersban.admin.reset") || sender.hasPermission("craftersban.admin")) {
                    return filter(Collections.singletonList("CONFIRM"), current);
                }
            }
            return Collections.emptyList();
        }

        if (cmd.equals("punish")) {
            if (args.length == 1) {
                return filterPlayers(current);
            }
            if (args.length == 2) {
                return filterTemplates(current);
            }
            return Collections.emptyList();
        }

        int offset = 0;
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equalsIgnoreCase("-s")) {
                offset = 1;
                break;
            }
        }

        int pos = args.length - 1 - offset;

        if (pos == 0 && PLAYER_ARG_COMMANDS.contains(cmd)) {
            return filterPlayers(current);
        }

        if (pos == 1 && DURATION_COMMANDS.contains(cmd)) {
            return filter(DEFAULT_DURATIONS, current);
        }

        return Collections.emptyList();
    }

    private List<String> filterPlayers(String prefix) {
        List<String> result = new ArrayList<>();
        for (org.bukkit.entity.Player p : Bukkit.getOnlinePlayers()) {
            if (p.getName().toLowerCase().startsWith(prefix.toLowerCase())) {
                result.add(p.getName());
            }
        }
        return result;
    }

    private List<String> filter(List<String> list, String prefix) {
        List<String> result = new ArrayList<>();
        for (String s : list) {
            if (s.toLowerCase().startsWith(prefix.toLowerCase())) {
                result.add(s);
            }
        }
        return result;
    }

    private List<String> filterTemplates(String prefix) {
        List<String> names = new ArrayList<>();
        File file = new File(plugin.getDataFolder(), "templates.yml");
        YamlConfiguration cfg;
        if (file.exists()) {
            cfg = YamlConfiguration.loadConfiguration(file);
        } else {
            java.io.InputStream in = plugin.getResource("templates.yml");
            if (in == null) {
                return names;
            }
            cfg = YamlConfiguration.loadConfiguration(
                new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8));
        }
        for (String key : cfg.getKeys(false)) {
            List<?> entries = cfg.getList(key);
            if (entries == null) {
                continue;
            }
            for (Object entry : entries) {
                if (entry instanceof java.util.Map) {
                    Object name = ((java.util.Map<?, ?>) entry).get("name");
                    if (name != null
                            && name.toString().toLowerCase().startsWith(prefix.toLowerCase())) {
                        names.add(name.toString());
                    }
                }
            }
        }
        return names;
    }

    private boolean hasCommandPermission(CommandSender sender, String cmd) {
        if (sender.hasPermission("craftersban.admin")) {
            return true;
        }
        return switch (cmd) {
            case "craftersban", "craftersbanadmin" ->
                sender.hasPermission("craftersban.admin.help")
                    || sender.hasPermission("craftersban.admin.reload")
                    || sender.hasPermission("craftersban.admin.info")
                    || sender.hasPermission("craftersban.admin.import")
                    || sender.hasPermission("craftersban.admin.reset");
            case "ipban" -> sender.hasPermission("craftersban.ipban") || sender.hasPermission("craftersban.ban.ip");
            case "ipmute" -> sender.hasPermission("craftersban.ipmute") || sender.hasPermission("craftersban.mute.ip");
            case "removewarn" -> sender.hasPermission("craftersban.unwarn") || sender.hasPermission("craftersban.removewarn");
            case "sanctionlogs" -> sender.hasPermission("craftersban.logs.gui");
            case "log" -> sender.hasPermission("craftersban.logs.chat");
            default -> sender.hasPermission("craftersban." + cmd);
        };
    }
}

