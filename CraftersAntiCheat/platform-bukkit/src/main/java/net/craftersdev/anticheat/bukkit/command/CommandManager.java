package net.craftersdev.anticheat.bukkit.command;

import net.craftersdev.anticheat.api.check.CheckCategory;
import net.craftersdev.anticheat.api.data.IPlayerData;
import net.craftersdev.anticheat.api.event.PlayerViolationResetEvent;
import net.craftersdev.anticheat.bukkit.alerts.AlertManager;
import net.craftersdev.anticheat.bukkit.config.ConfigManager;
import net.craftersdev.anticheat.bukkit.config.Messages;
import net.craftersdev.anticheat.core.CraftersAntiCheatCore;
import net.craftersdev.anticheat.core.data.PlayerDataManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

public class CommandManager implements CommandExecutor, TabCompleter {

    private static final String PERM_ALERTS = "craftersanticheat.alerts";
    private static final String PERM_RELOAD = "craftersanticheat.reload";
    private static final String PERM_INFO = "craftersanticheat.info";
    private static final String PERM_RESET = "craftersanticheat.reset";

    private final Plugin plugin;
    private final CraftersAntiCheatCore core;
    private final ConfigManager configManager;
    private final AlertManager alertManager;

    public CommandManager(Plugin plugin, CraftersAntiCheatCore core,
                          ConfigManager configManager, AlertManager alertManager) {
        this.plugin = plugin;
        this.core = core;
        this.configManager = configManager;
        this.alertManager = alertManager;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sendUsage(sender);
            return true;
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "alerts" -> handleAlerts(sender);
            case "reload" -> handleReload(sender);
            case "info" -> handleInfo(sender, args);
            case "reset" -> handleReset(sender, args);
            default -> sendUsage(sender);
        }
        return true;
    }

    private void handleAlerts(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            sender.sendMessage(ChatColor.RED + "Only players can toggle alerts.");
            return;
        }
        if (!player.hasPermission(PERM_ALERTS)) {
            player.sendMessage(Messages.get("cmd.no_permission"));
            return;
        }
        alertManager.toggleAlerts(player);
    }

    private void handleReload(CommandSender sender) {
        if (!sender.hasPermission(PERM_RELOAD)) {
            sender.sendMessage(Messages.get("cmd.no_permission"));
            return;
        }
        configManager.reload();
        core.getCheckManager().getChecks().forEach(check -> {
            if (check instanceof net.craftersdev.anticheat.core.check.AbstractCheck abs) {
                configManager.loadCheckSettings(abs);
            }
        });
        for (Player p : Bukkit.getOnlinePlayers()) {
            PlayerDataManager pdm = core.getPlayerDataManager();
            pdm.getOrCreate(p.getUniqueId(), p.getName());
            core.getCheckManager().getChecks().forEach(check -> {
                if (check instanceof net.craftersdev.anticheat.core.check.AbstractCheck abs) {
                    configManager.loadCheckSettings(abs);
                }
            });
        }
        sender.sendMessage(Messages.get("cmd.reload_done"));
    }

    private void handleInfo(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERM_INFO)) {
            sender.sendMessage(Messages.get("cmd.no_permission"));
            return;
        }
        Player target;
        if (args.length >= 2) {
            target = Bukkit.getPlayer(args[1]);
            if (target == null) {
                sender.sendMessage(Messages.format("cmd.player_not_found", "{player}", args[1]));
                return;
            }
        } else {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(ChatColor.RED + "Usage: /cac info <player>");
                return;
            }
            target = player;
        }
        UUID uuid = target.getUniqueId();
        IPlayerData data = core.getPlayerData(uuid);
        if (data == null) {
            sender.sendMessage(Messages.format("cmd.player_not_found", "{player}", target.getName()));
            return;
        }
        sender.sendMessage(Messages.get("cmd.info.header"));
        sender.sendMessage(Messages.format("cmd.info.player", "{player}", target.getName()));
        double trust = data.getTrustScore();
        sender.sendMessage(Messages.format("cmd.info.trust_score", "{trust_score}", String.format("%.2f", trust)));
        String status = resolveStatus(trust);
        sender.sendMessage(Messages.format("cmd.info.status", "{status}", status));
        int totalVls = 0;
        for (CheckCategory cat : CheckCategory.values()) {
            totalVls += data.getViolationsByCategory().getOrDefault(cat, 0);
        }
        final int finalTotalVls = totalVls;
        sender.sendMessage(Messages.format("cmd.info.violations_total", "{violations_total}", String.valueOf(finalTotalVls)));
        String lastFlag = "None";
        long lastFlagTime = data.getLastFlagTime();
        if (lastFlagTime > 0) {
            LocalDateTime ldt = LocalDateTime.ofInstant(Instant.ofEpochMilli(lastFlagTime), ZoneId.systemDefault());
            lastFlag = ldt.format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        }
        sender.sendMessage(Messages.format("cmd.info.last_flag", "{last_flag}", lastFlag));
        String lastCheck = Optional.ofNullable(data.getLastFlagCheck()).filter(s -> !s.isEmpty()).orElse("None");
        sender.sendMessage(Messages.format("cmd.info.last_flag_check", "{last_flag_check}", lastCheck));
    }

    private void handleReset(CommandSender sender, String[] args) {
        if (!sender.hasPermission(PERM_RESET)) {
            sender.sendMessage(Messages.get("cmd.no_permission"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(ChatColor.RED + "Usage: /cac reset <player>");
            return;
        }
        Player target = Bukkit.getPlayer(args[1]);
        if (target == null) {
            sender.sendMessage(Messages.format("cmd.player_not_found", "{player}", args[1]));
            return;
        }
        UUID uuid = target.getUniqueId();
        IPlayerData data = core.getPlayerData(uuid);
        if (data == null) {
            sender.sendMessage(Messages.format("cmd.player_not_found", "{player}", args[1]));
            return;
        }
        data.resetViolations();
        PlayerViolationResetEvent resetEvent = new PlayerViolationResetEvent(target, data);
        Bukkit.getPluginManager().callEvent(resetEvent);
        sender.sendMessage(Messages.format("cmd.reset_done", "{player}", target.getName()));
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(Messages.get("cmd.usage"));
    }

    private String resolveStatus(double trust) {
        if (trust >= 90.0) return ChatColor.GREEN + "SAFE";
        if (trust >= 70.0) return ChatColor.YELLOW + "WATCH";
        if (trust >= 40.0) return ChatColor.GOLD + "SUSPECT";
        return ChatColor.RED + "FLAGGED";
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> subs = new ArrayList<>(Arrays.asList("alerts", "reload", "info", "reset"));
            String input = args[0].toLowerCase(Locale.ROOT);
            subs.removeIf(s -> !s.startsWith(input));
            return subs;
        }
        if (args.length == 2) {
            String sub = args[0].toLowerCase(Locale.ROOT);
            if (sub.equals("info") || sub.equals("reset")) {
                String input = args[1].toLowerCase(Locale.ROOT);
                List<String> names = new ArrayList<>();
                for (Player p : Bukkit.getOnlinePlayers()) {
                    if (p.getName().toLowerCase(Locale.ROOT).startsWith(input)) {
                        names.add(p.getName());
                    }
                }
                return names;
            }
        }
        return Collections.emptyList();
    }
}
