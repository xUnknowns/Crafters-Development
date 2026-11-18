package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.RecordsException;
import com.craftersstaff.plugin.gate.RecordsWire;
import com.craftersstaff.plugin.objects.Note;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import com.google.inject.Inject;
import com.google.inject.Singleton;

/**
 * Notes, now owned by the Rust core.
 *
 * <p>Ids, status transitions and the ownership rule ({@code author or admin}) live in
 * {@code records.rs}. What stays here is the part that needs a server: the request a player
 * makes before a note is closed, and the menu render.</p>
 *
 * <p>The dialog state ({@link Request}) is deliberately in memory: it describes a click a player
 * just made, not a fact worth persisting, and a restart should simply forget it.</p>
 */
@Singleton
@SuppressWarnings("deprecation")
public class NoteManager {

    /** Four inner rows, the layout the shipped menu file draws. Override with content-slots. */
    private static final int[] DEFAULT_NOTE_SLOTS = {
            10, 11, 12, 13, 14, 15, 16,
            19, 20, 21, 22, 23, 24, 25,
            28, 29, 30, 31, 32, 33, 34,
            37, 38, 39, 40, 41, 42, 43
    };

    private final CraftersStaffPlugin plugin;

    /** A player asked to close a note and is waiting for the confirmation. */
    public static class Request {
        public final UUID requester;
        public final UUID noteId;

        public Request(UUID requester, UUID noteId) {
            this.requester = requester;
            this.noteId = noteId;
        }
    }

    private final Map<UUID, Request> pendingRequests = new HashMap<>();

    @Inject
    public NoteManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    private RecordsClient records() {
        return plugin.getRecords();
    }

    /** Publishes a note and resolves with the row the core created. */
    public CompletableFuture<Note> addNote(String targetName, String staffName, String content) {
        return records().submitNote(targetName, staffName, content)
                .thenApply(reply -> {
                    RecordsWire.Ack ack = reply.require(
                            com.craftersgate.api.wire.GateWire.RecordsEffect.ACK,
                            RecordsWire::ack);
                    return new Note(ack.id(), ack.numeric(), targetName, staffName, content,
                            System.currentTimeMillis(), Note.NoteStatus.PENDING, 0L);
                });
    }

    /** Removes a note. The core refuses when {@code actor} is neither the author nor an admin. */
    public CompletableFuture<Void> removeNote(UUID noteId, String actor, boolean admin) {
        return records().removeNote(noteId, actor, admin).thenApply(reply -> null);
    }

    /** Full row for the click that opens a note, or empty when it no longer exists. */
    public CompletableFuture<Optional<Note>> getNote(UUID noteId) {
        return records().findNote(noteId);
    }

    /** Marks a note as resolved and resolves with the updated row. */
    public CompletableFuture<Note> completeNote(UUID noteId, String actor, boolean admin) {
        return records().completeNote(noteId, actor, admin)
                .thenCompose(reply -> records().findNote(noteId))
                .thenApply(found -> found.orElseThrow(() -> new RecordsException(
                        "records.not-found", noteId.toString())));
    }

    /** Applies an explicit status change; {@code COMPLETED} is refused here, use {@link #completeNote}. */
    public CompletableFuture<Note> setStatus(UUID noteId, Note.NoteStatus status, String actor,
                                             boolean admin) {
        return records().setNoteStatus(noteId, status, actor, admin)
                .thenCompose(reply -> records().findNote(noteId))
                .thenApply(found -> found.orElseThrow(() -> new RecordsException(
                        "records.not-found", noteId.toString())));
    }

    /** Completed notes of one player, ten per page, newest completion first. */
    public CompletableFuture<RecordsClient.RecordsPage<Note>> history(String targetName, int page) {
        return records().noteHistory(targetName, page);
    }

    /**
     * Confirms a pending request: {@code owner} steps aside and {@code nextStaff} takes the case.
     *
     * <p>The transfer is one decision in the core, not a status write plus a staff write, so a
     * half-applied handover is impossible.</p>
     */
    public CompletableFuture<Note> acceptRequest(UUID noteId, String owner, String nextStaff,
                                                 boolean admin) {
        return records().assignNote(noteId, nextStaff, owner, admin)
                .thenCompose(reply -> records().findNote(noteId))
                .thenApply(found -> found.orElseThrow(() -> new RecordsException(
                        "records.not-found", noteId.toString())));
    }

    public void addRequest(UUID ownerId, UUID requesterId, UUID noteId) {
        pendingRequests.put(ownerId, new Request(requesterId, noteId));
    }

    public Request getRequest(UUID ownerId) {
        return pendingRequests.get(ownerId);
    }

    public void removeRequest(UUID ownerId) {
        pendingRequests.remove(ownerId);
    }

    public void openNotesMenu(Player player) {
        openNotesMenu(player, 0);
    }

    /** Reads the page off the main thread and opens it once the answer arrives. */
    public void openNotesMenu(Player player, int page) {
        records().notePage(Math.max(0, page), null, "").whenComplete((data, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin,
                                "Could not read notes: " + failure.getMessage());
                        return;
                    }
                    if (!player.isOnline()) {
                        return;
                    }
                    render(player, data);
                }));
    }

    private void render(Player player, RecordsClient.RecordsPage<Note> data) {
        FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/notes");
        int page = data.page();
        String title = ColorUtils.translate(menuConfig.getString("menu-title", "&8Notes Manager - Page %page%")
                .replace("%craftersstaff_page%", String.valueOf(page + 1)));
        int size = menuConfig.getInt("size", 54);

        StaffMenuHolder holder = StaffMenuHolder.menu(StaffMenuHolder.Kind.NOTES).page(page);
        Inventory inv = Bukkit.createInventory(holder, size, title);
        holder.attach(inv);

        if (menuConfig.contains("items.filler")) {
            String materialName = menuConfig.getString("items.filler.material", "GRAY_STAINED_GLASS_PANE");
            String displayName = menuConfig.getString("items.filler.name", " ");
            Material material = VersionUtils.getMaterial(materialName, "STAINED_GLASS_PANE");
            ItemStack filler = new ItemStack(material);
            if (VersionUtils.isLegacy() && materialName.contains("GLASS_PANE")) VersionUtils.setDurability(filler, (short) 7);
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
            String mat = menuConfig.getString("items.header.material", "WRITABLE_BOOK");
            String name = ColorUtils.translate(menuConfig.getString("items.header.name", "<#f5b841><b>Notes</b>"))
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
            inv.setItem(menuConfig.getInt("items.header.slot", 4), createItem(VersionUtils.getMaterial(mat, "PAPER"), name, lore));
        }

        int[] noteSlots = contentSlots(menuConfig, DEFAULT_NOTE_SLOTS);
        int slotIdx = 0;

        String pendingLabel = ColorUtils.translate(menuConfig.getString("status-labels.pending", "&a✔ PENDING"));
        String progressLabel = ColorUtils.translate(menuConfig.getString("status-labels.in_progress", "&6⚠ IN PROGRESS"));
        String resolvedLabel = ColorUtils.translate(menuConfig.getString("status-labels.resolved", "&2✔ RESOLVED"));

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

        // The core already returns the rows newest first, so the old reverse() is gone.
        for (Note note : data.items()) {
            if (slotIdx >= noteSlots.length) break;

            String materialName = menuConfig.getString("items.note-item.material", "PAPER");
            String name = ColorUtils.translate(menuConfig.getString("items.note-item.name", "&eNote #%id%")
                    .replace("%craftersstaff_id%", String.valueOf(note.getNumericId())));

            List<String> lore = new ArrayList<>();
            String status;
            if (note.getStatus() == Note.NoteStatus.IN_PROGRESS) {
                status = progressLabel;
            } else if (note.getStatus() == Note.NoteStatus.COMPLETED) {
                status = resolvedLabel;
            } else {
                status = pendingLabel;
            }

            for (String line : menuConfig.getStringList("items.note-item.lore")) {
                line = line.replace("%craftersstaff_target%", note.getTargetName())
                           .replace("%craftersstaff_staff%", note.getStaffName())
                           .replace("%craftersstaff_date%", sdf.format(new Date(note.getTimestamp())))
                           .replace("%craftersstaff_status%", status)
                           .replace("%craftersstaff_content%", note.getContent());
                lore.add(ColorUtils.translate(line));
            }

            ItemStack item = VersionUtils.createItem(VersionUtils.getMaterial(materialName, "PAPER"), name, lore);
            ItemMeta meta = item.getItemMeta();

            if (VersionUtils.MAJOR_VERSION >= 14) {
                org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "note_id");
                meta.getPersistentDataContainer().set(key, org.bukkit.persistence.PersistentDataType.STRING, note.getId().toString());
            } else {
                List<String> metaLore = meta.getLore();
                metaLore.add(ColorUtils.translate("&0id:" + note.getId().toString()));
                meta.setLore(metaLore);
            }
            item.setItemMeta(meta);

            inv.setItem(noteSlots[slotIdx++], item);
        }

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

        if (page < data.totalPages() - 1 && menuConfig.contains("items.next-page")) {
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

    /**
     * Slots the notes are laid out on, in reading order.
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
