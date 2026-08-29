package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.objects.Report;
import com.craftersstaff.plugin.utils.ColorUtils;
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
import java.util.stream.Collectors;
@SuppressWarnings("deprecation")

public class ReportCommand implements CommandExecutor, TabCompleter, Listener {

    private final CraftersStaffPlugin plugin;

    public ReportCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.must-be-player"));
            return true;
        }

        Player player = (Player) sender;

        if (args.length == 0) {
            if (player.hasPermission("craftersstaff.report.admin")) {
                plugin.getReportManager().openReportsMenu(player);
            } else {
                sendUsage(player);
            }
            return true;
        }

        if (args[0].equalsIgnoreCase("list")) {
            if (!player.hasPermission("craftersstaff.report.admin")) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                return true;
            }
            plugin.getReportManager().openReportsMenu(player);
            return true;
        }

        if (args.length < 3) {
            sendUsage(player);
            return true;
        }

        String targetName = args[0];
        if (targetName.equalsIgnoreCase(player.getName())) {
            player.sendMessage(plugin.getConfigManager().getMessage("reports.self-report-error", "&cYou cannot report yourself."));
            return true;
        }
        
        String category = args[1];
        String explanation = String.join(" ", Arrays.copyOfRange(args, 2, args.length));

        // Validate category
        List<String> categories = plugin.getConfig().getStringList("features.reports.categories");
        if (!categories.contains(category)) {
            String msg = plugin.getConfigManager().getMessage("reports.invalid-category", "\u0026cInvalid category. Valid categories: %craftersstaff_categories%")
                    .replace("%craftersstaff_categories%", String.join(", ", categories));
            player.sendMessage(msg);
            return true;
        }

        plugin.getReportManager().addReport(player.getName(), targetName, category, explanation);
        player.sendMessage(plugin.getConfigManager().getMessage("reports.submitted", "&aReport submitted successfully!"));
        
        // Notify staff
        String staffMsg = plugin.getConfigManager().getMessage("reports.notification", "\u0026eNew report from \u0026f%craftersstaff_reporter% \u0026eagainst \u0026c%craftersstaff_reported% \u0026efor \u00266%craftersstaff_category%")
                .replace("%craftersstaff_reporter%", player.getName())
                .replace("%craftersstaff_reported%", targetName)
                .replace("%craftersstaff_category%", category);
        
        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("craftersstaff.report.notify")) {
                online.sendMessage(staffMsg);
            }
        }

        return true;
    }

    private void sendUsage(Player player) {
        player.sendMessage(ColorUtils.translate("&cUsage: /report <player> <category> <explanation>"));
        List<String> categories = plugin.getConfig().getStringList("features.reports.categories");
        player.sendMessage(ColorUtils.translate("&7Categories: &f" + String.join(", ", categories)));
        if (player.hasPermission("craftersstaff.report.admin")) {
            player.sendMessage(ColorUtils.translate("&e/report list &7- View reports menu"));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> completions = Bukkit.getOnlinePlayers().stream().map(p -> p.getName()).collect(Collectors.toList());
            if (sender.hasPermission("craftersstaff.report.admin")) {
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
        org.bukkit.configuration.file.FileConfiguration cfg = plugin.getConfigManager().getConfig("menus/reports");
        String base = cfg.getString("menu-title", "&8Reports Manager - Page %page%");
        String prefix = base.split("%craftersstaff_page%")[0].replace("&", "Â§");
        if (!event.getView().getTitle().startsWith(ColorUtils.translate(prefix))) return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        ItemStack item = event.getCurrentItem();

        if (item == null || !item.hasItemMeta()) return;

        org.bukkit.configuration.file.FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/reports");
        int prevSlot = menuConfig.getInt("items.previous-page.slot", 48);
        int nextSlot = menuConfig.getInt("items.next-page.slot", 50);
        int closeSlot = menuConfig.getInt("items.close-button.slot", 49);

        org.bukkit.Material prevMat = com.craftersstaff.plugin.utils.VersionUtils.getMaterial(menuConfig.getString("items.previous-page.material", "ARROW"), "ARROW");
        org.bukkit.Material nextMat = com.craftersstaff.plugin.utils.VersionUtils.getMaterial(menuConfig.getString("items.next-page.material", "ARROW"), "ARROW");
        
        if (event.getSlot() == closeSlot) {
            player.closeInventory();
            return;
        } else if (event.getSlot() == nextSlot && item.getType() == nextMat) {
            int page = getPageFromTitle(event.getView().getTitle());
            plugin.getReportManager().openReportsMenu(player, page + 1);
            return;
        } else if (event.getSlot() == prevSlot && item.getType() == prevMat) {
            int page = Math.max(0, getPageFromTitle(event.getView().getTitle()) - 1);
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

        Report report = plugin.getReportManager().getReport(reportId);
        if (report == null) {
            player.sendMessage(ColorUtils.translate("&cReport no longer exists."));
            player.closeInventory();
            return;
        }

        if (event.getClick() == ClickType.LEFT) {
            // Delete report
            if (!player.hasPermission("craftersstaff.report.manage")) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                return;
            }
            if (report.getStatus() == Report.ReportStatus.INVESTIGATING) {
                player.sendMessage(plugin.getConfigManager().getMessage("reports.cannot-delete-investigating", "&cYou cannot delete a report that is currently being investigated."));
                return;
            }
            plugin.getReportManager().removeReport(reportId);
            player.sendMessage(plugin.getConfigManager().getMessage("reports.deleted", "\u0026aReport #%craftersstaff_id% deleted successfully.").replace("%craftersstaff_id%", String.valueOf(report.getNumericId())));
            plugin.getReportManager().openReportsMenu(player);
        } else if (event.getClick() == ClickType.RIGHT) {
            // Take charge
            if (!player.hasPermission("craftersstaff.report.manage")) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                return;
            }
            if (report.getStatus() == Report.ReportStatus.INVESTIGATING) {
                player.sendMessage(plugin.getConfigManager().getMessage("reports.already-investigating", "\u0026cThis report is already being investigated by %craftersstaff_staff%").replace("%craftersstaff_staff%", report.getStaffInCharge()));
                return;
            }
            report.setStatus(Report.ReportStatus.INVESTIGATING);
            report.setStaffInCharge(player.getName());
            plugin.getReportManager().saveReports();
            player.sendMessage(plugin.getConfigManager().getMessage("reports.took-charge", "\u0026aYou are now in charge of report #%craftersstaff_id%.").replace("%craftersstaff_id%", String.valueOf(report.getNumericId())));
            plugin.getReportManager().openReportsMenu(player);
        }
    }
    
    private int getPageFromTitle(String title) {
        String digits = title.replaceAll("[^0-9]", "");
        try {
            int oneBased = Integer.parseInt(digits);
            return Math.max(0, oneBased - 1);
        } catch (Exception e) {
            return 0;
        }
    }
}

