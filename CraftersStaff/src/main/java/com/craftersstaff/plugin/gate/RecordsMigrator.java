package com.craftersstaff.plugin.gate;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.objects.Report;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * One-time import of the YAML files the previous build used.
 *
 * <p>The rows are sent through the same {@code REPORT_IMPORT}/{@code NOTE_IMPORT} events the
 * database writes use, so the core keeps ownership of ids and of the numeric counter. The source
 * file is renamed to {@code *.imported} only after every row was accepted, which makes the whole
 * step idempotent: a crash halfway leaves the file in place and the next start retries.</p>
 *
 * <p>The old layout is not entirely consistent. {@code features.reports.yml} wrote to
 * {@code features.reports.<id>} but listed the keys under {@code reports}, so both roots are
 * read here. A file that does not exist is simply skipped.</p>
 */
public final class RecordsMigrator {

    private final CraftersStaffPlugin plugin;

    public RecordsMigrator(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    /** Starts the import. Safe to call when there is nothing to do. */
    public void run() {
        if (!plugin.getRecords().isReady()) {
            ConsoleUtil.info(plugin, "Records store is not ready yet, so the legacy YAML import is skipped.");
            return;
        }
        importReports(plugin.getDataFolder());
        importNotes(plugin.getDataFolder());
    }

    private void importReports(File dataFolder) {
        File source = new File(dataFolder, "features.reports.yml");
        if (!source.isFile()) {
            return;
        }
        FileConfiguration yaml = YamlConfiguration.loadConfiguration(source);
        List<Report> rows = new ArrayList<>();

        for (String key : keys(yaml, "features.reports", "reports")) {
            try {
                UUID id = UUID.fromString(key);
                String path = pathOf(yaml, key, "features.reports", "reports");
                rows.add(new Report(
                        id,
                        yaml.getLong(path + ".numericId", 0L),
                        yaml.getString(path + ".reporter", ""),
                        yaml.getString(path + ".reported", ""),
                        yaml.getString(path + ".category", ""),
                        yaml.getString(path + ".explanation", ""),
                        yaml.getLong(path + ".timestamp", 0L),
                        reportStatus(yaml.getString(path + ".status", "PENDING")),
                        yaml.getString(path + ".staffInCharge", "None")));
            } catch (IllegalArgumentException invalid) {
                ConsoleUtil.warn(plugin, "Skipping the malformed report key " + key
                        + " in features.reports.yml.");
            }
        }

        if (rows.isEmpty()) {
            archive(source);
            return;
        }

        List<CompletableFuture<Void>> writes = new ArrayList<>();
        for (Report row : rows) {
            writes.add(plugin.getRecords().importReport(row));
        }
        CompletableFuture.allOf(writes.toArray(new CompletableFuture[0]))
                .thenRun(() -> {
                    ConsoleUtil.info(plugin, "Imported " + rows.size() + " report(s) from features.reports.yml.");
                    archive(source);
                })
                .exceptionally(failure -> {
                    ConsoleUtil.warn(plugin, "Report import stopped early and the file was kept for the next start: "
                            + failure.getMessage());
                    return null;
                });
    }

    private void importNotes(File dataFolder) {
        File source = new File(dataFolder, "notes.yml");
        if (!source.isFile()) {
            return;
        }
        FileConfiguration yaml = YamlConfiguration.loadConfiguration(source);
        List<Note> rows = new ArrayList<>();

        for (String key : keys(yaml, "notes")) {
            try {
                UUID id = UUID.fromString(key);
                String path = pathOf(yaml, key, "notes");
                rows.add(new Note(
                        id,
                        yaml.getLong(path + ".numericId", 0L),
                        yaml.getString(path + ".target", ""),
                        yaml.getString(path + ".staff", ""),
                        yaml.getString(path + ".content", ""),
                        yaml.getLong(path + ".timestamp", 0L),
                        noteStatus(yaml.getString(path + ".status", "PENDING")),
                        yaml.getLong(path + ".completedAt", 0L)));
            } catch (IllegalArgumentException invalid) {
                ConsoleUtil.warn(plugin, "Skipping the malformed note key " + key + " in notes.yml.");
            }
        }

        if (rows.isEmpty()) {
            archive(source);
            return;
        }

        List<CompletableFuture<Void>> writes = new ArrayList<>();
        for (Note row : rows) {
            writes.add(plugin.getRecords().importNote(row));
        }
        CompletableFuture.allOf(writes.toArray(new CompletableFuture[0]))
                .thenRun(() -> {
                    ConsoleUtil.info(plugin, "Imported " + rows.size() + " note(s) from notes.yml.");
                    archive(source);
                })
                .exceptionally(failure -> {
                    ConsoleUtil.warn(plugin, "Note import stopped early and the file was kept for the next start: "
                            + failure.getMessage());
                    return null;
                });
    }

    /** Keys of the first root that actually holds rows. */
    private static List<String> keys(FileConfiguration yaml, String... roots) {
        for (String root : roots) {
            ConfigurationSection section = yaml.getConfigurationSection(root);
            if (section != null && !section.getKeys(false).isEmpty()) {
                return new ArrayList<>(section.getKeys(false));
            }
        }
        return List.of();
    }

    /**
     * The root a key lives in.
     *
     * <p>{@code features.reports} is tried first because it matches the legacy writer; a file
     * that only has {@code reports} is still read correctly.</p>
     */
    private static String pathOf(FileConfiguration yaml, String key, String... roots) {
        for (String root : roots) {
            if (yaml.contains(root + "." + key)) {
                return root + "." + key;
            }
        }
        return roots[0] + "." + key;
    }

    private static Report.ReportStatus reportStatus(String raw) {
        return "INVESTIGATING".equalsIgnoreCase(raw)
                ? Report.ReportStatus.INVESTIGATING
                : Report.ReportStatus.PENDING;
    }

    private static Note.NoteStatus noteStatus(String raw) {
        if ("COMPLETED".equalsIgnoreCase(raw) || "RESOLVED".equalsIgnoreCase(raw)) {
            return Note.NoteStatus.COMPLETED;
        }
        if ("IN_PROGRESS".equalsIgnoreCase(raw) || "INPROGRESS".equalsIgnoreCase(raw)) {
            return Note.NoteStatus.IN_PROGRESS;
        }
        return Note.NoteStatus.PENDING;
    }

    /** Keeps the original bytes under {@code <name>.imported}; the plugin never reads it again. */
    private static void archive(File source) {
        File target = new File(source.getParentFile(), source.getName() + ".imported");
        try {
            Files.move(source.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            source.renameTo(target);
        }
    }
}
