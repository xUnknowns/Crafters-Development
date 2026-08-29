package dev.crafters.ads.command;

import dev.crafters.ads.CraftersAds;
import dev.crafters.ads.gui.menus.MainMenu;
import dev.crafters.ads.manager.AdManager;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public class AdCommand implements TabExecutor {

    private final CraftersAds plugin;
    @SuppressWarnings("unused")
    private final AdManager adManager;
    private final Map<String, SubCommand> subCommands = new HashMap<>();

    public AdCommand(CraftersAds plugin, AdManager adManager) {
        this.plugin = plugin;
        this.adManager = adManager;
        registerSubCommands();
    }

    private void registerSubCommands() {
        // Register anonymous classes for each subcommand to keep it compact
        
        subCommands.put("menu", new SubCommand() {
            @Override public String getName() { return "menu"; }
            @Override public String getDescription() { return "Open the Ads Menu"; }
            @Override public String getSyntax() { return "/ad menu"; }
            @Override public String getPermission() { return "craftersads.gui"; }
            @Override public void execute(CommandSender sender, String[] args) {
                if (sender instanceof Player) {
                    new MainMenu(plugin).open((Player) sender);
                }
            }
        });

        subCommands.put("help", new SubCommand() {
            @Override public String getName() { return "help"; }
            @Override public String getDescription() { return "Shows this help page"; }
            @Override public String getSyntax() { return "/ad help [page]"; }
            @Override public String getPermission() { return ""; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<green>--- CraftersAds Help ---"));
                for (SubCommand sub : subCommands.values()) {
                    if (sub.getPermission().isEmpty() || sender.hasPermission(sub.getPermission())) {
                        sender.sendMessage(MiniMessage.miniMessage().deserialize("<yellow>" + sub.getSyntax() + " <gray>- " + sub.getDescription()));
                    }
                }
            }
        });
        
        subCommands.put("history", new SubCommand() {
            @Override public String getName() { return "history"; }
            @Override public String getDescription() { return "View your ads history"; }
            @Override public String getSyntax() { return "/ad history"; }
            @Override public String getPermission() { return "craftersads.use"; }
            @Override public void execute(CommandSender sender, String[] args) {
                if (sender instanceof Player) {
                    new dev.crafters.ads.gui.menus.MyAdsMenu(plugin, plugin.getRepository(), 1).open((Player) sender);
                }
            }
        });

        // Add dummy implementations for preview, cooldown, cancel, create for now, they'll be fleshed out in the manager
        subCommands.put("cooldown", new SubCommand() {
            @Override public String getName() { return "cooldown"; }
            @Override public String getDescription() { return "Check your ad cooldown"; }
            @Override public String getSyntax() { return "/ad cooldown"; }
            @Override public String getPermission() { return "craftersads.use"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Cooldown check is under construction."));
            }
        });
        
        subCommands.put("preview", new SubCommand() {
            @Override public String getName() { return "preview"; }
            @Override public String getDescription() { return "Preview an ad message"; }
            @Override public String getSyntax() { return "/ad preview <message>"; }
            @Override public String getPermission() { return "craftersads.use"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Preview check is under construction."));
            }
        });
        
        subCommands.put("cancel", new SubCommand() {
            @Override public String getName() { return "cancel"; }
            @Override public String getDescription() { return "Cancel your active ad"; }
            @Override public String getSyntax() { return "/ad cancel"; }
            @Override public String getPermission() { return "craftersads.use"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Cancel check is under construction."));
            }
        });
        
        subCommands.put("create", new SubCommand() {
            @Override public String getName() { return "create"; }
            @Override public String getDescription() { return "Create a new ad directly"; }
            @Override public String getSyntax() { return "/ad create <duration> [-color] [-title] [-discord] <msg>"; }
            @Override public String getPermission() { return "craftersads.deploy"; }
            @Override public void execute(CommandSender sender, String[] args) {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<gray>Direct creation via command is under construction. Please use /ad menu"));
            }
        });
    }

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (args.length == 0) {
            SubCommand menu = subCommands.get("menu");
            if (sender.hasPermission(menu.getPermission())) {
                menu.execute(sender, args);
            } else {
                sender.sendMessage(MiniMessage.miniMessage().deserialize("<red>No permission."));
            }
            return true;
        }

        SubCommand subCommand = subCommands.get(args[0].toLowerCase());
        if (subCommand == null) {
            sender.sendMessage(MiniMessage.miniMessage().deserialize(plugin.getConfig().getString("messages.errors.unknown-command", "<red>Unknown command.")));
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
