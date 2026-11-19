package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.RecordsException;
import com.craftersstaff.plugin.gate.RecordsWire;
import com.craftersstaff.plugin.objects.Report;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.StaffMenuHolder;
import com.craftersstaff.plugin.utils.VersionUtils;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.google.inject.Inject;
import com.google.inject.Singleton;

/**
 * Reports, now owned by the Rust core.
 *
 * <p>Nothing here assigns an id, validates a category or keeps a cache: {@code gate-store}
 * publishes the row and answers with the assigned identity, so two servers sharing one MySQL
 * database can no longer hand out the same number twice. This class keeps exactly what needs
 * Bukkit: the menu render and the Discord webhook.</p>
 *
 * <p>Every public operation returns a future. Callers that touch the server chain onto the main
 * thread; the menu itself does that internally so a command only has to call
 * {@link #openReportsMenu(Player)}.</p>
 */
@Singleton
@SuppressWarnings("deprecation")
public class ReportManager {

    /** Four inner rows, the layout the shipped menu file draws. Override with content-slots. */
    private static final int[] DEFAULT_REPORT_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final CraftersStaffPlugin plugin;

    @Inject
    public ReportManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    private RecordsClient records() {
        return plugin.getRecords();
    }

    /**
     * Publishes a report and resolves with the row the core created, which carries the id and
     * the numeric number the menu prints.
     */
    public CompletableFuture<Report> addReport(String reporterName, String reportedName,
                                               String category, String explanation) {
        return records().submitReport(reporterName, reportedName, category, explanation)
                .thenApply(reply -> {
                    RecordsWire.Ack ack = reply.require(
                            com.craftersgate.api.wire.GateWire.RecordsEffect.ACK,
                            RecordsWire::ack);
                    return new Report(ack.id(), ack.numeric(), reporterName, reportedName,
                            category, explanation, System.currentTimeMillis(),
                            Report.ReportStatus.PENDING, "None");
                })
                .thenApply(report -> {
                    // The webhook reads config.yml and schedules its own async request, so it
                    // belongs on the main thread like every other Bukkit touch.
                    Bukkit.getScheduler().runTask(plugin, () -> sendReportWebhook(report));
                    return report;
                });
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

    /** Removes a report. The core refuses when it is under investigation. */
    public CompletableFuture<Boolean> removeReport(UUID reportId) {
        return records().removeReport(reportId).thenApply(reply -> true);
    }

    /** Full row for the click that opens a report, or empty when it no longer exists. */
    public CompletableFuture<Optional<Report>> getReport(UUID reportId) {
        return records().findReport(reportId);
    }

    /** Moves a report to {@code INVESTIGATING} and resolves with the updated row. */
    public CompletableFuture<Report> claimReport(UUID reportId, String staff) {
        return records().claimReport(reportId, staff)
                .thenCompose(reply -> records().findReport(reportId))
                .thenApply(found -> found.orElseThrow(() -> new RecordsException(
                        "records.not-found", reportId.toString())));
    }

    public void openReportsMenu(Player player) {
        openReportsMenu(player, 0);
    }

    /**
     * Reads the page off the main thread and opens it once the answer arrives.
     *
     * <p>The player may have disconnected while the query ran, so the render is guarded by an
     * {@code isOnline} check instead of letting the inventory leak.</p>
     */
    public void openReportsMenu(Player player, int page) {
        records().reportPage(Math.max(0, page), null, "").whenComplete((data, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin,
                                "Could not read reports: " + failure.getMessage());
                        return;
                    }
                    if (!player.isOnline()) {
                        return;
                    }
                    render(player, data);
                }));
    }

    private void render(Player player, RecordsClient.RecordsPage<Report> data) {
        FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/reports");
        int page = data.page();
        String title = ColorUtils.translate(menuConfig.getString("menu-title", "&8Reports Manager - Page %page%")
                .replace("%craftersstaff_page%", String.valueOf(page + 1)));
        int size = menuConfig.getInt("size", 54);

        StaffMenuHolder holder = StaffMenuHolder.menu(StaffMenuHolder.Kind.REPORTS).page(page);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.attach(inv);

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

        // Optional header panel: shows the totals so staff know how much is queued.
        if (menuConfig.contains("items.header")) {
            String mat = menuConfig.getString("items.header.material", "BOOK");
            String name = ColorUtils.translate(menuConfig.getString("items.header.name", "<#f5b841><b>Reports</b>"))
                    .replace("%craftersstaff_total%", String.valueOf(data.totalItems()))
                    .replace("%craftersstaff_page%", String.valueOf(page + 1))
                    .replace("%craftersstaff_pages%", String.valueOf(Math.max(1, data.totalPages())));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.header.lore")) {
                lore.add(ColorUtils.translate(line)
                        .replace("%craftersstaff_total%", String.valueOf(data.totalItems()))
                        .replace("%craftersstaff_page%", String.valueOf(page + 1))
                        .replace("%craftersstaff_pages%", String.valueOf(Math.max(1, data.totalPages()))));
            }
            inv.setItem(menuConfig.getInt("items.header.slot", 4), createItem(VersionUtils.getMaterial(mat, "BOOK"), name, lore));
        }

        int[] reportSlots = contentSlots(menuConfig, DEFAULT_REPORT_SLOTS);
        int slotIdx = 0;

        String pendingLabel = ColorUtils.translate(menuConfig.getString("status-labels.pending", "&a✔ PENDING"));
        String progressLabel = ColorUtils.translate(menuConfig.getString("status-labels.investigating", "&6⚠ INVESTIGATING"));

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

        // The core already returns the rows newest first, so the old reverse() is gone.
        for (Report report : data.items()) {
            if (slotIdx >= reportSlots.length) break;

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

        if (page > 0 && menuConfig.contains("items.previous-page")) {
            String mat = menuConfig.getString("items.previous-page.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.previous-page.name", "&ePrevious Page")
                    .replace("%craftersstaff_prev_page%", String.valueOf(page)));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.previous-page.lore")) {
                lore.add(ColorUtils.translate(line.replace("%craftersstaff_prev_page%", String.valueOf(page))));
            }
            inv.setItem(menuConfig.getInt("items.previous-page.slot", 18), createItem(VersionUtils.getMaterial(mat, "ARROW"), name, lore));
        }

        if (page < data.totalPages() - 1 && menuConfig.contains("items.next-page")) {
            String mat = menuConfig.getString("items.next-page.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.next-page.name", "&eNext Page")
                    .replace("%craftersstaff_next_page%", String.valueOf(page + 2)));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.next-page.lore")) {
                lore.add(ColorUtils.translate(line.replace("%craftersstaff_next_page%", String.valueOf(page + 2))));
            }
            inv.setItem(menuConfig.getInt("items.next-page.slot", 27), createItem(VersionUtils.getMaterial(mat, "ARROW"), name, lore));
        }

        if (menuConfig.contains("items.close-button")) {
            String mat = menuConfig.getString("items.close-button.material", "ARROW");
            String name = ColorUtils.translate(menuConfig.getString("items.close-button.name", "&cClose"));
            List<String> lore = new ArrayList<>();
            for (String line : menuConfig.getStringList("items.close-button.lore")) {
                lore.add(ColorUtils.translate(line));
            }
            inv.setItem(menuConfig.getInt("items.close-button.slot", 53), createItem(VersionUtils.getMaterial(mat, "ARROW"), name, lore));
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

    /**
     * Slots the reports are laid out on, in reading order.
     *
     * <p>{@code content-slots} in the menu file wins so the layout stays configurable; the default
     * is the four inner rows the shipped file documents.</p>
     */
    private static int[] contentSlots(FileConfiguration menuConfig, int[] fallback) {
        List<Integer> configured = menuConfig.getIntegerList("content-slots");
        if (configured.isEmpty()) {
            return fallback;
        }
        int[] slots = new int[configured.size()];
        for (int index = 0; index < slots.length; index++) {
            slots[index] = configured.get(index);
        }
        return slots;
    }
}
