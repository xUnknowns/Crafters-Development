package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.utils.TimeFormatter;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import dev.xunknown.craftersban.utils.UUIDFetcher;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;

import net.kyori.adventure.text.format.NamedTextColor;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public class LogCommand implements CommandExecutor {

    private final CraftersBan plugin;


    
    @Inject
    public LogCommand(CraftersBan plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!dev.xunknown.craftersban.utils.CommandPermissions.has(sender, "craftersban.logs.chat")) {
            plugin.getMessageManager().sendComponent(sender, "errors.no-permission");
            return true;
        }

        if (args.length < 1) {
            plugin.getMessageManager().sendComponent(sender, "errors.usage-history");
            return true;
        }

        String targetName = args[0];
        int requestedPage = 1;

        if (args.length >= 2) {
            try {
                requestedPage = Integer.parseInt(args[1]);
            } catch (NumberFormatException e) {
                plugin.getMessageManager().sendComponent(sender, "errors.invalid-page");
                return true;
            }
        }

        final int page = Math.max(1, requestedPage);

        CompletableFuture.runAsync(() -> {
            Player targetOnline = Bukkit.getPlayerExact(targetName);
            UUID targetUuid = null;

            if (targetOnline != null) {
                targetUuid = targetOnline.getUniqueId();
            } else {
                targetUuid = UUIDFetcher.getUUID(targetName);
                if (targetUuid == null) {
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        plugin.getMessageManager().send(sender, "errors.player-not-found", "%craftersban_player%", targetName);
                    });
                    return;
                }
            }

            int limit = 10;
            List<Punishment> history = plugin.getPunishmentRepository().getPlayerHistory(targetUuid, page, limit);
            int total = plugin.getPunishmentRepository().getHistoryCount(targetUuid);
            int maxPages = (int) Math.ceil(total / (double) limit);
            if (maxPages == 0) maxPages = 1;


            final int finalMaxPages = maxPages;

            Bukkit.getScheduler().runTask(plugin, () -> {
                if (history.isEmpty() && page == 1) {
                    plugin.getMessageManager().sendComponent(sender, "history.no-records", "%craftersban_player%", targetName);
                    return;
                } else if (history.isEmpty()) {
                    plugin.getMessageManager().sendComponent(sender, "history.no-records-page", "%craftersban_page%", String.valueOf(page));
                    return;
                }

                sender.sendMessage(plugin.getMessageManager().parseComponent(plugin.getMessageManager().getRawString("history.line")));
                sender.sendMessage(plugin.getMessageManager().parseComponent(plugin.getMessageManager().getRawString("history.log-header", "%craftersban_player%", targetName, "%craftersban_total%", String.valueOf(total))));
                
                for (Punishment p : history) {
                    String duration = p.isPermanent() ? "Permanent" : TimeFormatter.formatDuration(p.getDuration());
                    String statusLabel = (p.getRemovedAt() != null && p.getRemovedAt() > 0L)
                        ? "REVOKED"
                        : (p.isActive() ? "ACTIVE" : (p.isExpired() ? "EXPIRED" : "INACTIVE"));
                    String server = p.getServer() != null ? p.getServer() : "Server";
                    String hoverText = "<yellow>Details:\n" +
                                       "<gray>Sanction ID: <white>#" + p.getId() + "\n" +
                                       "<gray>Category ID: <white>#" + p.getTypeId() + "\n" +
                                       "<gray>Status: <white>" + statusLabel + "\n" +
                                       "<gray>Staff: <white>" + (p.getStaffName() != null ? p.getStaffName() : "CONSOLE") + "\n" +
                                       "<gray>Server: <white>" + server + "\n" +
                                       "<gray>Date: <white>" + TimeFormatter.formatDate(p.getStart()) + " " + TimeFormatter.formatTime(p.getStart());
                    
                    Component punishmentLine = plugin.getMessageManager().parseComponent(
                            "<gray>- <dark_gray>[#" + p.getId() + "]</dark_gray> [" + p.getType().name() + " | " + statusLabel + "] <white>" + p.getReason() + " <gray>(" + duration + ")"
                        ).hoverEvent(HoverEvent.showText(plugin.getMessageManager().parseComponent(hoverText)));
                    
                    sender.sendMessage(punishmentLine);
                }

                // Interactive Pagination Footer
                Component footer = Component.empty();
                if (page > 1) {
                    footer = footer.append(Component.text("[◀ Previous] ")
                            .color(NamedTextColor.GREEN)
                            .clickEvent(ClickEvent.runCommand("/log " + targetName + " " + (page - 1)))
                            .hoverEvent(HoverEvent.showText(Component.text("Page " + (page - 1)))));
                } else {
                    footer = footer.append(Component.text("[◀ Previous] ").color(NamedTextColor.DARK_GRAY));
                }

                footer = footer.append(Component.text("Page " + page + " of " + finalMaxPages + " ").color(NamedTextColor.GRAY));

                if (page < finalMaxPages) {
                    footer = footer.append(Component.text("[Next ▶]")
                            .color(NamedTextColor.GREEN)
                            .clickEvent(ClickEvent.runCommand("/log " + targetName + " " + (page + 1)))
                            .hoverEvent(HoverEvent.showText(Component.text("Page " + (page + 1)))));
                } else {
                    footer = footer.append(Component.text("[Next ▶]").color(NamedTextColor.DARK_GRAY));
                }

                sender.sendMessage(footer);
                sender.sendMessage(plugin.getMessageManager().parseComponent(plugin.getMessageManager().getRawString("history.line")));
            });
        });

        return true;
    }
}

