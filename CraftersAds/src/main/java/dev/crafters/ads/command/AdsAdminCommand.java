package dev.crafters.ads.command;

import dev.crafters.ads.CraftersAds;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class AdsAdminCommand implements TabExecutor {

    private final CraftersAds plugin;
    private final Map<String, SubCommand> subCommands = new HashMap<>();

    public AdsAdminCommand(CraftersAds plugin) {
        this.plugin = plugin;
        registerSubCommands();
    }

    private void registerSubCommands() {
        subCommands.put("help", new SubCommand() {
            @Override public String getName() { return "help"; }
            @Override public String getDescription() { return "Shows this help page"; }
            @Override public String getSyntax() { return "/adsadmin help"; }
            @Override public String getPermission() { return "craftersads.admin"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<green>--- AdsAdmin Help ---"));
                for (SubCommand sub : subCommands.values()) {
                    if (sub.getPermission().isEmpty() || sender.hasPermission(sub.getPermission())) {
                        sender.sendMessage(MiniMessage.miniMessage().deserialize("<yellow>" + sub.getSyntax() + " <gray>- " + sub.getDescription()));
                    }
                }
            }
        });

        subCommands.put("reload", new SubCommand() {
            @Override public String getName() { return "reload"; }
            @Override public String getDescription() { return "Reload all configurations"; }
            @Override public String getSyntax() { return "/adsadmin reload"; }
            @Override public String getPermission() { return "craftersads.admin.reload"; }
            @Override public void execute(CommandSender sender, String[] args) {
                plugin.reloadConfig();
                plugin.getMenuConfigManager().load();
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<green>Configs reloaded."));
            }
        });

        subCommands.put("list", new SubCommand() {
            @Override public String getName() { return "list"; }
            @Override public String getDescription() { return "List all active ads"; }
            @Override public String getSyntax() { return "/adsadmin list"; }
            @Override public String getPermission() { return "craftersads.admin.list"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>List command under construction."));
            }
        });
        
        subCommands.put("cancel", new SubCommand() {
            @Override public String getName() { return "cancel"; }
            @Override public String getDescription() { return "Cancel a player's ad"; }
            @Override public String getSyntax() { return "/adsadmin cancel <player|id>"; }
            @Override public String getPermission() { return "craftersads.admin.cancel"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Cancel command under construction."));
            }
        });

        subCommands.put("cancelall", new SubCommand() {
            @Override public String getName() { return "cancelall"; }
            @Override public String getDescription() { return "Purge all active/queued ads"; }
            @Override public String getSyntax() { return "/adsadmin cancelall"; }
            @Override public String getPermission() { return "craftersads.admin.cancel"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Cancelall command under construction."));
            }
        });

        subCommands.put("mute", new SubCommand() {
            @Override public String getName() { return "mute"; }
            @Override public String getDescription() { return "Mute a player from creating ads"; }
            @Override public String getSyntax() { return "/adsadmin mute <player> [duration] [reason]"; }
            @Override public String getPermission() { return "craftersads.admin.mute"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Mute command under construction."));
            }
        });

        subCommands.put("webhook", new SubCommand() {
            @Override public String getName() { return "webhook"; }
            @Override public String getDescription() { return "Manage Discord webhooks"; }
            @Override public String getSyntax() { return "/adsadmin webhook <test|toggle>"; }
            @Override public String getPermission() { return "craftersads.admin.webhook"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Webhook command under construction."));
            }
        });
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            SubCommand help = subCommands.get("help");
            if (sender.hasPermission(help.getPermission())) {
                help.execute(sender, args);
            } else {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<red>No permission."));
            }
            return true;
        }

        SubCommand subCommand = subCommands.get(args[0].toLowerCase());
        if (subCommand == null) {
            sender.sendMessage(MiniMessage.miniMessage().deserialize(plugin.getConfig().getString("messages.errors.unknown-command", "<red>Unknown admin command.")));
            return true;
        }

        if (!subCommand.getPermission().isEmpty() && !sender.hasPermission(subCommand.getPermission())) {
            sender.sendMessage(MiniMessage.miniMessage().deserialize(plugin.getConfig().getString("messages.errors.no-permission", "<red>No permission.")));
            return true;
        }

        subCommand.execute(sender, args);
        return true;
    }

    @Override
    public @Nullable List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String alias, @NotNull String[] args) {
        if (args.length == 1) {
            return subCommands.values().stream()
                    .filter(sub -> sub.getPermission().isEmpty() || sender.hasPermission(sub.getPermission()))
                    .map(sub -> sub.getName())
                    .filter(name -> name.startsWith(args[0].toLowerCase()))
                    .collect(Collectors.toList());
        }
        
        SubCommand subCommand = subCommands.get(args[0].toLowerCase());
        if (subCommand != null && (subCommand.getPermission().isEmpty() || sender.hasPermission(subCommand.getPermission()))) {
            return subCommand.getTabCompletions(sender, args);
        }

        return new ArrayList<>();
    }
}
