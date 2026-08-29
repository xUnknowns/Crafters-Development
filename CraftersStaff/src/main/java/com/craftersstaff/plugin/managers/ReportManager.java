package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.objects.Report;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.VersionUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.*;

import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
@SuppressWarnings("deprecation")
public class ReportManager {

    private final CraftersStaffPlugin plugin;
    private final List<Report> reports = new ArrayList<>();
    private File reportsFile;
    private FileConfiguration reportsConfig;
    private long nextReportId = 1;

    @Inject
    public ReportManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        loadReports();
    }

    private void loadReports() {
        reportsFile = new File(plugin.getDataFolder(), "features.reports.yml");
        if (!reportsFile.exists()) {
            try {
                reportsFile.createNewFile();
            } catch (IOException e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Could not create reports.yml!");
            }
        }
        reportsConfig = YamlConfiguration.loadConfiguration(reportsFile);

        nextReportId = reportsConfig.getLong("nextId", 1);

        reports.clear();
        if (reportsConfig.contains("reports")) {
            for (String key : reportsConfig.getConfigurationSection("reports").getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    long numericId = reportsConfig.getLong("features.reports." + key + ".numericId", 0);
                    String reporter = reportsConfig.getString("features.reports." + key + ".reporter");
                    String reported = reportsConfig.getString("features.reports." + key + ".reported");
                    String category = reportsConfig.getString("features.reports." + key + ".category");
                    String explanation = reportsConfig.getString("features.reports." + key + ".explanation");
                    long timestamp = reportsConfig.getLong("features.reports." + key + ".timestamp");
                    String statusStr = reportsConfig.getString("features.reports." + key + ".status", "PENDING");
                    Report.ReportStatus status = Report.ReportStatus.valueOf(statusStr);
                    String staffInCharge = reportsConfig.getString("features.reports." + key + ".staffInCharge", "None");

                    reports.add(new Report(id, numericId, reporter, reported, category, explanation, timestamp, status, staffInCharge));
                } catch (Exception e) {
                    com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Invalid report: " + key);
                }
            }
        }
    }

    public void saveReports() {
        if (reportsFile == null || reportsConfig == null) return;

        reportsConfig.set("nextId", nextReportId);
        reportsConfig.set("reports", null); // Clear old
        for (Report report : reports) {
            String path = "features.reports." + report.getId().toString();
            reportsConfig.set(path + ".numericId", report.getNumericId());
            reportsConfig.set(path + ".reporter", report.getReporterName());
            reportsConfig.set(path + ".reported", report.getReportedName());
            reportsConfig.set(path + ".category", report.getCategory());
            reportsConfig.set(path + ".explanation", report.getExplanation());
            reportsConfig.set(path + ".timestamp", report.getTimestamp());
            reportsConfig.set(path + ".status", report.getStatus().name());
            reportsConfig.set(path + ".staffInCharge", report.getStaffInCharge());
        }

        try {
            reportsConfig.save(reportsFile);
        } catch (IOException e) {
            com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Could not save reports.yml!");
        }
    }

    public void addReport(String reporterName, String reportedName, String category, String explanation) {
        Report report = new Report(UUID.randomUUID(), nextReportId++, reporterName, reportedName, category, explanation, System.currentTimeMillis(), Report.ReportStatus.PENDING, "None");
        reports.add(report);
        saveReports();
        sendReportWebhook(report);
    }

    private void sendReportWebhook(Report report) {
        FileConfiguration config = plugin.getConfigManager().getConfig("config");
        if (!config.getBoolean("features.discord-webhook.events.report", true)) return;

        String globalUrl = config.getString("features.discord-webhook.url");
        String specificUrl = config.getString("features.discord-webhook.urls.report");
        String url = (specificUrl != null && !specificUrl.isEmpty()) ? specificUrl : globalUrl;

        if (url == null || url.equalsIgnoreCase("none") || url.isEmpty()) return;

        boolean useEmbed = config.getBoolean("features.discord-webhook.use-embed", true);
        int color = config.getInt("features.discord-webhook.embed-color", 16711680);

        String title = config.getString("features.discord-webhook.messages.report.title", "New Report");
        String description = config.getString("features.discord-webhook.messages.report.description", "**Reporter:** %craftersstaff_reporter%\n**Reported:** %craftersstaff_reported%\n**Category:** %craftersstaff_category%\n**Reason:** %craftersstaff_reason%")
                .replace("%craftersstaff_reporter%", report.getReporterName())
                .replace("%craftersstaff_reported%", report.getReportedName())
                .replace("%craftersstaff_category%", report.getCategory())
                .replace("%craftersstaff_reason%", report.getExplanation());
        String content = config.getString("features.discord-webhook.messages.report.content", "ðŸš© **Report** | New report from **%craftersstaff_reporter%** against **%craftersstaff_reported%** for **%craftersstaff_category%**.")
                .replace("%craftersstaff_reporter%", report.getReporterName())
                .replace("%craftersstaff_reported%", report.getReportedName())
                .replace("%craftersstaff_category%", report.getCategory())
                .replace("%craftersstaff_reason%", report.getExplanation());

        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
            try {
                com.craftersstaff.plugin.utils.DiscordWebhook webhook = new com.craftersstaff.plugin.utils.DiscordWebhook(url);
                if (useEmbed) {
                    com.craftersstaff.plugin.utils.DiscordWebhook.EmbedObject embed = new com.craftersstaff.plugin.utils.DiscordWebhook.EmbedObject()
                            .setTitle(title)
                            .setDescription(description)
                            .setColor(new java.awt.Color(color));
                    webhook.addEmbed(embed);
                } else {
                    webhook.setContent(content);
                }
                webhook.execute();
            } catch (Exception e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Failed to send report webhook: " + e.getMessage());
            }
        });
    }

    public void removeReport(UUID reportId) {
        reports.removeIf(r -> r.getId().equals(reportId));
        saveReports();
    }

    public Report getReport(UUID id) {
        return reports.stream().filter(r -> r.getId().equals(id)).findFirst().orElse(null);
    }

    public void openReportsMenu(Player player) {
        openReportsMenu(player, 0);
    }

    public void openReportsMenu(Player player, int page) {
        FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/reports");
        String title = ColorUtils.translate(menuConfig.getString("menu-title", "&8Reports Manager - Page %page%")
                .replace("%craftersstaff_page%", String.valueOf(page + 1)));
        int size = menuConfig.getInt("size", 54);
        
        Inventory inv = Bukkit.createInventory(null, size, title);
        
        // Fill items from config (filler)
        if (menuConfig.contains("items.filler")) {
            String materialName = menuConfig.getString("items.filler.material", "BLACK_STAINED_GLASS_PANE");
            String displayName = menuConfig.getString("items.filler.name", " ");
            Material material = VersionUtils.getMaterial(materialName, "STAINED_GLASS_PANE");
            ItemStack filler = new ItemStack(material);
            if (VersionUtils.isLegacy() && materialName.contains("GLASS_PANE")) VersionUtils.setDurability(filler, (short) 15);
            ItemMeta meta = filler.getItemMeta();
            if (meta != null) {
                meta.setDisplayName(ColorUtils.translate(displayName));
                filler.setItemMeta(meta);
            }
            
            for (int slot : menuConfig.getIntegerList("items.filler.slots")) {
                if (slot >= 0 && slot < size) inv.setItem(slot, filler);
            }
        }
        
        List<Report> reportsList = new ArrayList<>(reports);
        Collections.reverse(reportsList);
        
        int pageSize = 28;
        int totalReports = reportsList.size();
        int totalPages = (int) Math.ceil((double) totalReports / pageSize);

        if (page < 0) page = 0;
        if (page >= totalPages && totalPages > 0) page = totalPages - 1;

        int start = page * pageSize;
        int end = Math.min(start + pageSize, totalReports);
        
        int[] reportSlots = {10,11,12,13,14,15,16, 19,20,21,22,23,24,25, 28,29,30,31,32,33,34, 37,38,39,40,41,42,43};
        int slotIdx = 0;
        
        String pendingLabel = ColorUtils.translate(menuConfig.getString("status-labels.pending", "&aâœ” PENDING"));
        String progressLabel = ColorUtils.translate(menuConfig.getString("status-labels.investigating", "&6âš  INVESTIGATING"));

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

        for (int i = start; i < end; i++) {
            if (slotIdx >= reportSlots.length) break;
            Report report = reportsList.get(i);
            
            String materialName = menuConfig.getString("items.report-item.material", "PAPER");
            String name = ColorUtils.translate(menuConfig.getString("items.report-item.name", "&eReport #%id%")
                    .replace("%craftersstaff_id%", String.valueOf(report.getNumericId())));
            
            List<String> lore = new ArrayList<>();
            String status = pendingLabel;
            if (report.getStatus() == Report.ReportStatus.INVESTIGATING) status = progressLabel;

            for (String line : menuConfig.getStringList("items.report-item.lore")) {
                line = line.replace("%craftersstaff_reporter%", report.getReporterName())
                           .replace("%craftersstaff_reported%", report.getReportedName())
                           .replace("%craftersstaff_category%", report.getCategory())
                           .replace("%craftersstaff_date%", sdf.format(new Date(report.getTimestamp())))
                           .replace("%craftersstaff_status%", status)
                           .replace("%craftersstaff_staff%", report.getStaffInCharge())
                           .replace("%craftersstaff_explanation%", report.getExplanation());
                lore.add(ColorUtils.translate(line));
            }
            
            ItemStack item = VersionUtils.createItem(VersionUtils.getMaterial(materialName, "PAPER"), name, lore);
            ItemMeta meta = item.getItemMeta();
            
            if (VersionUtils.MAJOR_VERSION >= 14) {
                org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "report_id");
                meta.getPersistentDataContainer().set(key, org.bukkit.persistence.PersistentDataType.STRING, report.getId().toString());
            } else {
                List<String> metaLore = meta.getLore();
                metaLore.add(ColorUtils.translate("&0id:" + report.getId().toString()));
                meta.setLore(metaLore);
            }
            item.setItemMeta(meta);
            
            inv.setItem(reportSlots[slotIdx++], item);
        }
        
        // Navigation buttons
        if (page > 0 && menuConfig.contains("items.previous-page")) {
            String mat = menuConfig.getString("items.previous-page.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.previous-page.name", "&ePrevious Page")
                    .replace("%craftersstaff_prev_page%", String.valueOf(page)));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.previous-page.lore")) {
                lore.add(ColorUtils.translate(line.replace("%craftersstaff_prev_page%", String.valueOf(page))));
            }
            inv.setItem(menuConfig.getInt("items.previous-page.slot", 48), createItem(VersionUtils.getMaterial(mat, "ARROW"), name, lore));
        }
        
        if (page < totalPages - 1 && menuConfig.contains("items.next-page")) {
            String mat = menuConfig.getString("items.next-page.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.next-page.name", "&eNext Page")
                    .replace("%craftersstaff_next_page%", String.valueOf(page + 2)));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.next-page.lore")) {
                lore.add(ColorUtils.translate(line.replace("%craftersstaff_next_page%", String.valueOf(page + 2))));
            }
            inv.setItem(menuConfig.getInt("items.next-page.slot", 50), createItem(VersionUtils.getMaterial(mat, "ARROW"), name, lore));
        }
        
        if (menuConfig.contains("items.close-button")) {
            String mat = menuConfig.getString("items.close-button.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.close-button.name", "&cClose"));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.close-button.lore")) {
                lore.add(ColorUtils.translate(line));
            }
            inv.setItem(menuConfig.getInt("items.close-button.slot", 49), createItem(VersionUtils.getMaterial(mat, "ARROW"), name, lore));
        }
        
        player.openInventory(inv);
    }

    private ItemStack createItem(Material material, String name, List<String> lore) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            meta.setDisplayName(name);
            meta.setLore(lore);
            item.setItemMeta(meta);
        }
        return item;
    }
}

