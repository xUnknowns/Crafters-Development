package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsException;
import com.craftersstaff.plugin.objects.Report;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.plugin.utils.StaffMenuHolder;
import com.craftersstaff.plugin.utils.VersionUtils;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.CompletionException;
import java.util.stream.Collectors;
@SuppressWarnings("deprecation")

public class ReportCommand implements CommandExecutor, TabCompleter, Listener {

    private final CraftersStaffPlugin plugin;

    public ReportCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        // Both entry points without arguments open the manager menu, so only a player can use them.
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(plugin.getConfigManager().getMessage("general.menu-player-only",
                        "&cThat command opens a menu, so only a player can run it."));
                return true;
            }
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.report.admin")) {
                plugin.getReportManager().openReportsMenu(player);
            } else {
                sendUsage(player);
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("list")) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(plugin.getConfigManager().getMessage("general.menu-player-only",
                        "&cThat command opens a menu, so only a player can run it."));
                return true;
            }
            if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.report.admin")) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                return true;
            }
            plugin.getReportManager().openReportsMenu(player);
            return true;
        }

        if (args.length < 3) {
            sendUsage(sender);
            return true;
        }

        // A report is signed by the player who files it, so it cannot come from the console.
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.must-be-player"));
            return true;
        }

        // /report <player> <category> <explanation> is a user command unless explicitly revoked.
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.report")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return true;
        }

        String targetName = args[0];
        if (targetName.equalsIgnoreCase(player.getName())) {
            player.sendMessage(plugin.getConfigManager().getMessage("reports.self-report-error", "&cYou cannot report yourself."));
            return true;
        }
        
        String category = args[1];
        String explanation = String.join(" ", Arrays.copyOfRange(args, 2, args.length));

        // config.yml stays the source of truth for the categories a player may type; the core
        // re-checks the shape on its side.
        List<String> categories = plugin.getConfig().getStringList("features.reports.categories");
        if (!categories.contains(category)) {
            String msg = plugin.getConfigManager().getMessage("reports.invalid-category", "\u0026cInvalid category. Valid categories: %craftersstaff_categories%")
                    .replace("%craftersstaff_categories%", String.join(", ", categories));
            player.sendMessage(msg);
            return true;
        }

        // The id and the number come back from the core, so the confirmation waits for it.
        plugin.getReportManager().addReport(player.getName(), targetName, category, explanation)
                .whenComplete((report, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        reportFailure(player, failure);
                        return;
                    }
                    if (!player.isOnline()) {
                        return;
                    }
                    player.sendMessage(plugin.getConfigManager().getMessage("reports.submitted", "&aReport submitted successfully!"));

                    String staffMsg = plugin.getConfigManager().getMessage("reports.notification", "\u0026eNew report from \u0026f%craftersstaff_reporter% \u0026eagainst \u0026c%craftersstaff_reported% \u0026efor \u00266%craftersstaff_category%")
                            .replace("%craftersstaff_reporter%", report.getReporterName())
                            .replace("%craftersstaff_reported%", report.getReportedName())
                            .replace("%craftersstaff_category%", report.getCategory());

                    for (Player online : Bukkit.getOnlinePlayers()) {
                        if (com.craftersstaff.plugin.utils.CommandPermissions.has(online, "craftersstaff.report.notify")) {
                            online.sendMessage(staffMsg);
                        }
                    }
                }));

        return true;
    }

    private void sendUsage(CommandSender sender) {
        sender.sendMessage(ColorUtils.translate("&cUsage: /report <player> <category> <explanation>"));
        List<String> categories = plugin.getConfig().getStringList("features.reports.categories");
        sender.sendMessage(ColorUtils.translate("&7Categories: &f" + String.join(", ", categories)));
        if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.report.admin")) {
            sender.sendMessage(ColorUtils.translate("&e/report list &7- View reports menu"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> completions = Bukkit.getOnlinePlayers().stream().map(p -> p.getName()).collect(Collectors.toList());
            if (com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.report.admin")) {
                completions.add("list");
            }
            return completions.stream().filter(s -> s.toLowerCase().startsWith(args[0].toLowerCase())).collect(Collectors.toList());
        }
        if (args.length == 2) {
            List<String> categories = plugin.getConfig().getStringList("features.reports.categories");
            return categories.stream().filter(s -> s.toLowerCase().startsWith(args[1].toLowerCase())).collect(Collectors.toList());
        }
        return Collections.emptyList();
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        StaffMenuHolder menu = StaffMenuHolder.of(event.getInventory());
        if (menu == null || menu.kind() != StaffMenuHolder.Kind.REPORTS) return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        ItemStack item = event.getCurrentItem();

        if (item == null || !item.hasItemMeta()) return;

        org.bukkit.configuration.file.FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/reports");
        int prevSlot = menuConfig.getInt("items.previous-page.slot", 18);
        int nextSlot = menuConfig.getInt("items.next-page.slot", 27);
        int closeSlot = menuConfig.getInt("items.close-button.slot", 53);

        org.bukkit.Material prevMat = com.craftersstaff.plugin.utils.VersionUtils.getMaterial(menuConfig.getString("items.previous-page.material", "ARROW"), "ARROW");
        org.bukkit.Material nextMat = com.craftersstaff.plugin.utils.VersionUtils.getMaterial(menuConfig.getString("items.next-page.material", "ARROW"), "ARROW");
        
        if (event.getSlot() == closeSlot) {
            player.closeInventory();
            return;
        } else if (event.getSlot() == nextSlot && item.getType() == nextMat) {
            plugin.getReportManager().openReportsMenu(player, menu.page() + 1);
            return;
        } else if (event.getSlot() == prevSlot && item.getType() == prevMat) {
            int page = Math.max(0, menu.page() - 1);
            plugin.getReportManager().openReportsMenu(player, page);
            return;
        }

        // Handle report item clicks
        UUID reportId = null;
        if (VersionUtils.MAJOR_VERSION >= 14) {
            org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "report_id");
            String idStr = item.getItemMeta().getPersistentDataContainer().get(key, org.bukkit.persistence.PersistentDataType.STRING);
            if (idStr != null) reportId = UUID.fromString(idStr);
        } else {
            List<String> lore = item.getItemMeta().getLore();
            if (lore != null && !lore.isEmpty()) {
                String lastLine = lore.get(lore.size() - 1);
                if (lastLine.contains("id:")) {
                    reportId = UUID.fromString(ColorUtils.stripColor(lastLine).replace("id:", ""));
                }
            }
        }

        if (reportId == null) return;

        // The row lives in the core now, so the click turns into a read before it decides.
        final UUID selectedId = reportId;
        final ClickType click = event.getClick();
        final int page = menu.page();

        plugin.getReportManager().getReport(selectedId).whenComplete((found, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        reportFailure(player, failure);
                        return;
                    }
                    if (!player.isOnline()) {
                        return;
                    }
                    Report report = found == null ? null : found.orElse(null);
                    if (report == null) {
                        player.sendMessage(ColorUtils.translate("&cReport no longer exists."));
                        player.closeInventory();
                        return;
                    }
                    if (click == ClickType.LEFT) {
                        deleteReport(player, report, page);
                    } else if (click == ClickType.RIGHT) {
                        claimReport(player, report, page);
                    }
                }));
    }

    /** Left click: deletes the report, unless the core still considers it evidence. */
    private void deleteReport(Player player, Report report, int page) {
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.report.manage")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return;
        }
        if (report.getStatus() == Report.ReportStatus.INVESTIGATING) {
            player.sendMessage(plugin.getConfigManager().getMessage("reports.cannot-delete-investigating", "&cYou cannot delete a report that is currently being investigated."));
            return;
        }
        plugin.getReportManager().removeReport(report.getId()).whenComplete((done, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        reportFailure(player, failure);
                    } else if (player.isOnline()) {
                        player.sendMessage(plugin.getConfigManager().getMessage("reports.deleted", "\u0026aReport #%craftersstaff_id% deleted successfully.")
                                .replace("%craftersstaff_id%", String.valueOf(report.getNumericId())));
                    }
                    if (player.isOnline()) {
                        plugin.getReportManager().openReportsMenu(player, page);
                    }
                }));
    }

    /** Right click: takes charge. The core refuses if somebody else already did. */
    private void claimReport(Player player, Report report, int page) {
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.report.manage")) {
            player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return;
        }
        if (report.getStatus() == Report.ReportStatus.INVESTIGATING) {
            player.sendMessage(plugin.getConfigManager().getMessage("reports.already-investigating", "\u0026cThis report is already being investigated by %craftersstaff_staff%")
                    .replace("%craftersstaff_staff%", report.getStaffInCharge()));
            return;
        }
        plugin.getReportManager().claimReport(report.getId(), player.getName()).whenComplete((updated, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        reportFailure(player, failure);
                    } else if (player.isOnline()) {
                        player.sendMessage(plugin.getConfigManager().getMessage("reports.took-charge", "\u0026aYou are now in charge of report #%craftersstaff_id%.")
                                .replace("%craftersstaff_id%", String.valueOf(report.getNumericId())));
                    }
                    if (player.isOnline()) {
                        plugin.getReportManager().openReportsMenu(player, page);
                    }
                }));
    }

    /**
     * Maps a core rejection onto the message this plugin already ships.
     *
     * <p>The codes are the contract of {@code records.rs}; the text stays in {@code messages.yml}
     * or, when there is no key for it, in the fallback of {@code getMessage}.</p>
     */
    private void reportFailure(Player player, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                ? failure.getCause()
                : failure;
        if (cause instanceof RecordsException) {
            RecordsException rejection = (RecordsException) cause;
            switch (rejection.code()) {
                case "records.self-report":
                    player.sendMessage(plugin.getConfigManager().getMessage("reports.self-report-error", "&cYou cannot report yourself."));
                    return;
                case "records.empty-target":
                    player.sendMessage(ColorUtils.translate("&cYou must name the player you are reporting."));
                    return;
                case "records.empty-category":
                case "records.empty-content":
                case "records.too-long":
                    player.sendMessage(ColorUtils.translate("&cThat report is incomplete or too long."));
                    return;
                case "records.not-found":
                    player.sendMessage(ColorUtils.translate("&cReport no longer exists."));
                    return;
                case "records.under-investigation":
                    player.sendMessage(plugin.getConfigManager().getMessage("reports.cannot-delete-investigating", "&cYou cannot delete a report that is currently being investigated."));
                    return;
                case "records.already-investigating":
                    player.sendMessage(plugin.getConfigManager().getMessage("reports.already-investigating", "\u0026cThis report is already being investigated by %craftersstaff_staff%")
                            .replace("%craftersstaff_staff%", rejection.detail()));
                    return;
                default:
                    break;
            }
        }
        Throwable causeForLog = cause == null ? failure : cause;
        ConsoleUtil.warn(plugin, "A report operation failed: " + causeForLog.getMessage());
        player.sendMessage(ColorUtils.translate("&cThe reports database is not available right now."));
    }
}

