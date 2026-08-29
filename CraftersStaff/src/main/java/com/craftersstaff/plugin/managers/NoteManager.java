package com.craftersstaff.plugin.managers;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.objects.Note;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import com.google.inject.Inject;
import com.google.inject.Singleton;

@Singleton
@SuppressWarnings("deprecation")
public class NoteManager {

    private final CraftersStaffPlugin plugin;
    private final List<Note> notes = new ArrayList<>();
    private File notesFile;
    private FileConfiguration notesConfig;
    private long nextNoteId = 1;
    
    public static class Request {
        public final UUID requester;
        public final UUID noteId;
        public Request(UUID r, UUID n) { requester = r; noteId = n; }
    }
    private final Map<UUID, Request> pendingRequests = new HashMap<>();

    @Inject
    public NoteManager(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        loadNotes();
        scheduleBackupTask();
    }

    private void loadNotes() {
        notesFile = new File(plugin.getDataFolder(), "notes.yml");
        if (!notesFile.exists()) {
            try {
                notesFile.createNewFile();
            } catch (IOException e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Could not create notes.yml!");
            }
        }
        notesConfig = YamlConfiguration.loadConfiguration(notesFile);
        
        long fileNextId = notesConfig.getLong("nextId", 1);
        long maxNumericId = 0;
        java.util.Set<Long> usedNumericIds = new java.util.HashSet<>();
        boolean adjustedIds = false;
        
        notes.clear();
        if (notesConfig.contains("notes")) {
            for (String key : notesConfig.getConfigurationSection("notes").getKeys(false)) {
                try {
                    UUID id = UUID.fromString(key);
                    long numericId = notesConfig.getLong("notes." + key + ".numericId", 0);
                    String target = notesConfig.getString("notes." + key + ".target");
                    String staff = notesConfig.getString("notes." + key + ".staff");
                    String content = notesConfig.getString("notes." + key + ".content");
                    long timestamp = notesConfig.getLong("notes." + key + ".timestamp");
                    String statusStr = notesConfig.getString("notes." + key + ".status", "PENDING");
                    long completedAt = notesConfig.getLong("notes." + key + ".completedAt", 0L);
                    Note.NoteStatus status = Note.NoteStatus.valueOf(statusStr);

                    if (numericId <= 0 || usedNumericIds.contains(numericId)) {
                        maxNumericId++;
                        numericId = maxNumericId;
                        adjustedIds = true;
                        com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Duplicate or invalid numericId detected for note " + key + ". Reassigned to " + numericId + ".");
                    } else if (numericId > maxNumericId) {
                        maxNumericId = numericId;
                    }

                    usedNumericIds.add(numericId);

                    notes.add(new Note(id, numericId, target, staff, content, timestamp, status, completedAt));
                } catch (Exception e) {
                    com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Invalid note: " + key);
                }
            }
        }
        
        long computedNext = maxNumericId + 1;
        nextNoteId = Math.max(fileNextId, computedNext <= 0 ? 1 : computedNext);
        
        if (nextNoteId <= maxNumericId) {
            nextNoteId = maxNumericId + 1;
            adjustedIds = true;
        }

        if (adjustedIds) {
            saveNotes();
        }
    }

    public void saveNotes() {
        if (notesFile == null || notesConfig == null) return;
        
        notesConfig.set("nextId", nextNoteId);
        notesConfig.set("notes", null); // Clear old
        for (Note note : notes) {
            String path = "notes." + note.getId().toString();
            notesConfig.set(path + ".numericId", note.getNumericId());
            notesConfig.set(path + ".target", note.getTargetName());
            notesConfig.set(path + ".staff", note.getStaffName());
            notesConfig.set(path + ".content", note.getContent());
            notesConfig.set(path + ".timestamp", note.getTimestamp());
            notesConfig.set(path + ".status", note.getStatus().name());
            notesConfig.set(path + ".completedAt", note.getCompletedAt());
        }
        
        try {
            notesConfig.save(notesFile);
        } catch (IOException e) {
            com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Could not save notes.yml!");
        }
    }

    public void addNote(String targetName, String staffName, String content) {
        Note note = new Note(UUID.randomUUID(), nextNoteId++, targetName, staffName, content, System.currentTimeMillis(), Note.NoteStatus.PENDING, 0L);
        notes.add(note);
        saveNotes();
    }

    public void removeNote(UUID noteId) {
        notes.removeIf(n -> n.getId().equals(noteId));
        saveNotes();
    }
    
    public Note getNote(UUID noteId) {
        return notes.stream().filter(n -> n.getId().equals(noteId)).findFirst().orElse(null);
    }

    public List<Note> getNotes() {
        return new ArrayList<>(notes);
    }

    public List<Note> getCompletedNotesForTarget(String targetName) {
        List<Note> result = new ArrayList<>();
        for (Note note : notes) {
            if (note.getStatus() == Note.NoteStatus.COMPLETED && note.getTargetName().equalsIgnoreCase(targetName)) {
                result.add(note);
            }
        }
        result.sort(Comparator.comparingLong((Note n) -> n.getCompletedAt()).reversed());
        return result;
    }

    public void openNotesMenu(Player player) {
        openNotesMenu(player, 0);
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

    public void openNotesMenu(Player player, int page) {
        FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/notes");
        String title = ColorUtils.translate(menuConfig.getString("menu-title", "&8Notes Manager - Page %page%")
                .replace("%craftersstaff_page%", String.valueOf(page + 1)));
        int size = menuConfig.getInt("size", 54);
        
        Inventory inv = Bukkit.createInventory(null, size, title);
        
        // Fill items from config (filler)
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
        
        List<Note> reversed = new ArrayList<>(notes);
        Collections.reverse(reversed);
        
        int pageSize = 28;
        int totalNotes = reversed.size();
        int totalPages = (int) Math.ceil((double) totalNotes / pageSize);
        
        if (page < 0) page = 0;
        if (page >= totalPages && totalPages > 0) page = totalPages - 1;
        
        int start = page * pageSize;
        int end = Math.min(start + pageSize, totalNotes);
        
        int[] noteSlots = {10,11,12,13,14,15,16, 19,20,21,22,23,24,25, 28,29,30,31,32,33,34, 37,38,39,40,41,42,43};
        int slotIdx = 0;
        
        String pendingLabel = ColorUtils.translate(menuConfig.getString("status-labels.pending", "&aâœ” PENDING"));
        String progressLabel = ColorUtils.translate(menuConfig.getString("status-labels.in_progress", "&6âš  IN PROGRESS"));
        String resolvedLabel = ColorUtils.translate(menuConfig.getString("status-labels.resolved", "&2âœ” RESOLVED"));

        SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

        for (int i = start; i < end; i++) {
            if (slotIdx >= noteSlots.length) break;
            Note note = reversed.get(i);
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

    private void scheduleBackupTask() {
        long interval = 24L * 60 * 60 * 20;
        Bukkit.getScheduler().runTaskTimer(plugin, this::backupNotesFile, interval, interval);
    }

    private void backupNotesFile() {
        if (notesFile == null || !notesFile.exists()) {
            return;
        }
        File backupDir = new File(plugin.getDataFolder(), "backups");
        if (!backupDir.exists()) {
            backupDir.mkdirs();
        }
        String timestamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
        File dest = new File(backupDir, "notes-" + timestamp + ".yml");
        try {
            Files.copy(notesFile.toPath(), dest.toPath(), StandardCopyOption.REPLACE_EXISTING);
            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "Notes backup created: " + dest.getName());
        } catch (IOException e) {
            com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Could not backup notes.yml: " + e.getMessage());
        }
    }
}

