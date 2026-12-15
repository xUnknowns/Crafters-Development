package com.craftersstaff.plugin.commands;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.RecordsClient;
import com.craftersstaff.plugin.gate.RecordsException;
import com.craftersstaff.plugin.managers.NoteManager;
import com.craftersstaff.plugin.objects.Note;
import com.craftersstaff.plugin.utils.ChatNotice;
import com.craftersstaff.plugin.utils.ColorUtils;
import com.craftersstaff.plugin.utils.ConsoleUtil;
import com.craftersstaff.plugin.utils.StaffMenuHolder;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;

import java.text.SimpleDateFormat;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletionException;

public class NoteCommand implements CommandExecutor, Listener, TabCompleter {

    private final CraftersStaffPlugin plugin;
    private final Map<UUID, UUID> completionConfirmation = new HashMap<>();

    public NoteCommand(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.note")) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        String sub = args[0].toLowerCase();

        // /note info only prints text, so the console can read it too.
        if (sub.equals("info")) {
            showCompletedNotes(sender, args);
            return true;
        }

        if (!(sender instanceof Player)) {
            // An unknown subcommand gets the help a player would see, not a refusal.
            boolean known = sub.equals("list") || sub.equals("add") || sub.equals("accept")
                    || sub.equals("deny") || sub.equals("remove");
            if (!known) {
                sendHelp(sender);
                return true;
            }
            // The rest either open a menu or act on the sender's own session.
            sender.sendMessage(plugin.getConfigManager().getMessage(
                    sub.equals("list") ? "general.menu-player-only" : "general.must-be-player",
                    sub.equals("list")
                            ? "&cThat command opens a menu, so only a player can run it."
                            : "&cOnly a player can run this command."));
            return true;
        }

        Player player = (Player) sender;

        switch (sub) {
            case "list":
                if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.note.list")) {
                    player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                    return true;
                }
                plugin.getNoteManager().openNotesMenu(player);
                log(player, "NOTE_LIST", "Opened notes GUI");
                break;

            case "add":
                if (!com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.note.add")) {
                    player.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
                    return true;
                }
                if (args.length < 3) {
                    player.sendMessage(ColorUtils.translate("&cUsage: /note add <player> <text>"));
                    return true;
                }
                final String target = args[1];
                if (target.equalsIgnoreCase(player.getName())) {
                    player.sendMessage(plugin.getConfigManager().getMessage("notes.self-note-error", "&cYou cannot add a note to yourself."));
                    return true;
                }
                final String content = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                plugin.getNoteManager().addNote(target, player.getName(), content)
                        .whenComplete((note, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                            if (failure != null) {
                                noteFailure(player, failure);
                                return;
                            }
                            if (!player.isOnline()) {
                                return;
                            }
                            player.sendMessage(plugin.getConfigManager().getMessage("notes.added", "&aNote added for %craftersstaff_target%.")
                                    .replace("%craftersstaff_target%", target));
                            log(player, "NOTE_ADD", "Added note for " + target + ": " + content);
                        }));
                break;
                
            case "accept": {
                NoteManager.Request req = plugin.getNoteManager().getRequest(player.getUniqueId());
                if (req == null) {
                    player.sendMessage(plugin.getConfigManager().getMessage("notes.request.none", "&cYou have no pending requests."));
                    return true;
                }
                final UUID acceptedId = req.noteId;
                final UUID requesterId = req.requester;
                final String requesterName = nameOf(requesterId);
                plugin.getNoteManager().removeRequest(player.getUniqueId());

                // The handover is one decision in the core: the case changes hands and reopens.
                plugin.getNoteManager().acceptRequest(acceptedId, player.getName(), requesterName, isAdmin(player))
                        .whenComplete((note, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                            if (failure != null) {
                                noteFailure(player, failure);
                                return;
                            }
                            if (player.isOnline()) {
                                player.sendMessage(plugin.getConfigManager().getMessage(
                                                "note-accepted-owner",
                                                "You accepted the request. You are no longer in charge of this case.")
                                        .replace("%craftersstaff_staff%", requesterName)
                                        .replace("%craftersstaff_id%", String.valueOf(note.getNumericId())));
                            }
                            Player requester = Bukkit.getPlayer(requesterId);
                            if (requester != null && requester.isOnline()) {
                                requester.sendMessage(plugin.getConfigManager().getMessage(
                                                "note-accepted-requester",
                                                "Staff %craftersstaff_staff% accepted your request. You are now in charge of case #%craftersstaff_id%.")
                                        .replace("%craftersstaff_staff%", player.getName())
                                        .replace("%craftersstaff_id%", String.valueOf(note.getNumericId())));
                            }
                            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "[Notes] " + timestamp() + " "
                                    + player.getName() + " accepted request for note #" + note.getNumericId()
                                    + " from " + requesterName);
                            log(player, "NOTE_ACCEPT", "Accepted request for note #" + note.getNumericId()
                                    + " from " + requesterName);
                        }));
                break;
            }

            case "deny": {
                if (args.length < 2) {
                    player.sendMessage(ColorUtils.translate("&cUsage: /note deny <reason>"));
                    return true;
                }
                NoteManager.Request denyReq = plugin.getNoteManager().getRequest(player.getUniqueId());
                if (denyReq == null) {
                    player.sendMessage(plugin.getConfigManager().getMessage("notes.request.none", "&cYou have no pending requests."));
                    return true;
                }
                final String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                final UUID deniedId = denyReq.noteId;
                final UUID denyRequesterId = denyReq.requester;
                final String denyRequesterName = nameOf(denyRequesterId);
                plugin.getNoteManager().removeRequest(player.getUniqueId());

                // Denying only reopens the case: the owner keeps it.
                plugin.getNoteManager().setStatus(deniedId, Note.NoteStatus.PENDING, player.getName(), isAdmin(player))
                        .whenComplete((note, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                            if (failure != null) {
                                noteFailure(player, failure);
                                return;
                            }
                            if (player.isOnline()) {
                                player.sendMessage(plugin.getConfigManager().getMessage(
                                                "note-denied-owner",
                                                "You denied the request from %craftersstaff_staff% for the reason: %craftersstaff_reason%.")
                                        .replace("%craftersstaff_staff%", denyRequesterName)
                                        .replace("%craftersstaff_reason%", reason));
                            }
                            Player requester = Bukkit.getPlayer(denyRequesterId);
                            if (requester != null && requester.isOnline()) {
                                requester.sendMessage(plugin.getConfigManager().getMessage(
                                                "note-denied-requester",
                                                "Staff %craftersstaff_staff% denied your request for case #%craftersstaff_id%. Reason: %craftersstaff_reason%.")
                                        .replace("%craftersstaff_staff%", player.getName())
                                        .replace("%craftersstaff_id%", String.valueOf(note.getNumericId()))
                                        .replace("%craftersstaff_reason%", reason));
                            }
                            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "[Notes] " + timestamp() + " "
                                    + player.getName() + " denied request for note #" + note.getNumericId()
                                    + " from " + denyRequesterName + " Reason: " + reason);
                            log(player, "NOTE_DENY", "Denied request for note #" + note.getNumericId()
                                    + " from " + denyRequesterName + " Reason: " + reason);
                        }));
                break;
            }

            case "remove":
                 player.sendMessage(ColorUtils.translate("&cPlease use /note list and Left-Click to remove notes."));
                 break;

            default:
                sendHelp(player);
                break;
        }

        return true;
    }
    
    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            return Arrays.asList("list", "add", "accept", "deny", "info", "remove");
        }
        if (args.length == 2 && args[0].equalsIgnoreCase("add")) {
            return null; // Return null to autocomplete online players
        }
        return Collections.emptyList();
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(ColorUtils.translate("&6&lNote System"));
        sender.sendMessage(ColorUtils.translate("&e/note list &7- Open notes menu"));
        sender.sendMessage(ColorUtils.translate("&e/note add <player> <text> &7- Add a note"));
        sender.sendMessage(ColorUtils.translate("&e/note accept &7- Accept a request to attend a note"));
        sender.sendMessage(ColorUtils.translate("&e/note deny <reason> &7- Deny a pending request"));
        sender.sendMessage(ColorUtils.translate("&e/note info <player> [page] &7- View completed notes"));
    }

    /**
     * {@code /note info <player> [page]}.
     *
     * <p>It prints text instead of opening an inventory, so the console gets the same answer a
     * player does; only the clickable page links are player-only.</p>
     */
    private void showCompletedNotes(CommandSender sender, String[] args) {
        if (!com.craftersstaff.plugin.utils.CommandPermissions.has(sender, "craftersstaff.note.list")) {
            sender.sendMessage(plugin.getConfigManager().getMessage("general.no-permission"));
            return;
        }
        if (args.length < 2) {
            sender.sendMessage(ColorUtils.translate("&cUsage: /note info <player> [page]"));
            return;
        }

        final String targetInfo = args[1];
        int requested = 1;
        if (args.length >= 3) {
            try {
                requested = Integer.parseInt(args[2]);
            } catch (NumberFormatException ignored) {
                requested = 1;
            }
        }
        final int pageIndex = Math.max(0, requested - 1);

        plugin.getNoteManager().history(targetInfo, pageIndex).whenComplete((data, failure) ->
                Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        noteFailure(sender, failure);
                        return;
                    }
                    if (!stillListening(sender)) {
                        return;
                    }
                    if (data.isEmpty()) {
                        sender.sendMessage(ColorUtils.translate("&cNo completed notes found for " + targetInfo + "."));
                        return;
                    }
                    int page = data.page();
                    int totalPages = Math.max(1, data.totalPages());

                    sender.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                    sender.sendMessage(ColorUtils.translate("&6Staff &7» &fUser Notes &7for &e" + targetInfo + " &7(Page " + (page + 1) + "/" + totalPages + ")"));

                    SimpleDateFormat sdf = new SimpleDateFormat("dd/MM/yyyy HH:mm");

                    for (Note n : data.items()) {
                        long completedAt = n.getCompletedAt() > 0 ? n.getCompletedAt() : n.getTimestamp();
                        String dateStr = sdf.format(new Date(completedAt));

                        sender.sendMessage(ColorUtils.translate("&7» &fUser Note &e#" + n.getNumericId() + " &7for &e" + targetInfo));
                        sender.sendMessage(ColorUtils.translate("&7» &fCompleted: &e" + dateStr));
                        sender.sendMessage(ColorUtils.translate("&7» &fStaff: &b" + n.getStaffName()));
                        sender.sendMessage(ColorUtils.translate("&7» &fNote: &f" + n.getContent()));
                        sender.sendMessage(" ");
                    }

                    if (sender instanceof Player viewer) {
                        // A paged listing ends with the two links. ChatNotice owns the chat
                        // component, so this class keeps using plain strings only.
                        boolean hasPrevious = page > 0;
                        boolean hasNext = page + 1 < totalPages;
                        ChatNotice.sendNavigation(viewer,
                                hasPrevious ? ColorUtils.translate("&a[Previous] ") : null,
                                hasPrevious ? "/note info " + targetInfo + " " + page : null,
                                hasNext ? ColorUtils.translate("&a[Next]") : null,
                                hasNext ? "/note info " + targetInfo + " " + (page + 2) : null);
                    } else {
                        sender.sendMessage(ColorUtils.translate("&7Pages: /note info " + targetInfo + " <page>"));
                    }
                    sender.sendMessage(ColorUtils.translate("&8§m----------------------------------------"));
                    if (sender instanceof Player actor) {
                        log(actor, "NOTE_INFO", "Viewed completed notes for " + targetInfo + " page " + (page + 1));
                    }
                }));
    }

    /** A player who logged out stops receiving output; the console always listens. */
    private boolean stillListening(CommandSender sender) {
        return !(sender instanceof Player player) || player.isOnline();
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent event) {
        StaffMenuHolder notesMenu = StaffMenuHolder.of(event.getInventory());
        if (notesMenu == null || notesMenu.kind() != StaffMenuHolder.Kind.NOTES) return;

        event.setCancelled(true);

        if (!(event.getWhoClicked() instanceof Player)) return;
        Player player = (Player) event.getWhoClicked();
        org.bukkit.inventory.ItemStack item = event.getCurrentItem();
        
        if (item == null || !item.hasItemMeta()) return;
        
        org.bukkit.configuration.file.FileConfiguration menuConfig = plugin.getConfigManager().getConfig("menus/notes");
        int prevSlot = menuConfig.getInt("items.previous-page.slot", 18);
        int nextSlot = menuConfig.getInt("items.next-page.slot", 27);
        int closeSlot = menuConfig.getInt("items.close-button.slot", 53);
        
        org.bukkit.Material prevMat = com.craftersstaff.plugin.utils.VersionUtils.getMaterial(menuConfig.getString("items.previous-page.material", "ARROW"), "ARROW");
        org.bukkit.Material nextMat = com.craftersstaff.plugin.utils.VersionUtils.getMaterial(menuConfig.getString("items.next-page.material", "ARROW"), "ARROW");
        
        if (event.getSlot() == closeSlot) {
            player.closeInventory();
            return;
        }
        
        if (event.getSlot() == nextSlot && item.getType() == nextMat) {
            plugin.getNoteManager().openNotesMenu(player, notesMenu.page() + 1);
            return;
        } else if (event.getSlot() == prevSlot && item.getType() == prevMat) {
            plugin.getNoteManager().openNotesMenu(player, Math.max(0, notesMenu.page() - 1));
            return;
        }
        
        if (item.getType().name().contains("PAPER")) {
            String idStr = null;
            org.bukkit.inventory.meta.ItemMeta meta = item.getItemMeta();
            if (meta == null) return;

            // Try PDC first (1.14+)
            if (com.craftersstaff.plugin.utils.VersionUtils.MAJOR_VERSION >= 14) {
                try {
                    org.bukkit.NamespacedKey key = new org.bukkit.NamespacedKey(plugin, "note_id");
                    if (meta.getPersistentDataContainer().has(key, org.bukkit.persistence.PersistentDataType.STRING)) {
                        idStr = meta.getPersistentDataContainer().get(key, org.bukkit.persistence.PersistentDataType.STRING);
                    }
                } catch (NoClassDefFoundError | NoSuchMethodError e) {
                    // Fallback
                }
            }
            
            // Fallback to lore
            if (idStr == null && meta.hasLore()) {
                idStr = noteIdFromLore(meta);
            }
            
            if (idStr == null) {
                return;
            }
            final UUID noteId;
            try {
                noteId = UUID.fromString(idStr);
            } catch (IllegalArgumentException malformed) {
                return;
            }

            final int page = notesMenu.page();
            final boolean left = event.isLeftClick();
            final boolean right = event.isRightClick();
            final boolean shift = event.isShiftClick();

            // The row lives in the core, so the click turns into a read before it decides.
            plugin.getNoteManager().getNote(noteId).whenComplete((found, failure) ->
                    Bukkit.getScheduler().runTask(plugin, () -> {
                        if (failure != null) {
                            noteFailure(player, failure);
                            return;
                        }
                        if (!player.isOnline()) {
                            return;
                        }
                        Note note = found == null ? null : found.orElse(null);
                        if (note == null) {
                            plugin.getNoteManager().openNotesMenu(player, page);
                            return;
                        }
                        if (left) {
                            leftClick(player, note, page, shift);
                        } else if (right) {
                            rightClick(player, note, page, shift);
                        }
                    }));
        }
    }

    /**
     * Reads the note id written into an item's lore.
     *
     * <p>Only items built before the plugin started storing the id in the persistent data
     * container reach this path. Paper deprecated {@code ItemMeta#getLore()} in favour of
     * Adventure, which this plugin cannot call because {@code net.kyori} is shaded and relocated,
     * so the legacy accessor is the only one available from 1.16 onwards.</p>
     */
    @SuppressWarnings("deprecation")
    private String noteIdFromLore(org.bukkit.inventory.meta.ItemMeta meta) {
        java.util.List<String> lore = meta.getLore();
        if (lore == null) {
            return null;
        }

        for (String line : lore) {
            if (line.contains("id:")) {
                return line.replaceAll("(?i)§[0-9a-fk-or]", "").replace("id:", "").trim();
            }
        }
        return null;
    }

    /** Left click removes, shift-left completes after a second click that confirms it. */
    private void leftClick(Player player, Note note, int page, boolean shift) {
        if (!shift) {
            if (!owns(player, note)) {
                player.sendMessage(ColorUtils.translate("&cYou can only remove your own notes."));
                return;
            }
            plugin.getNoteManager().removeNote(note.getId(), player.getName(), isAdmin(player))
                    .whenComplete((ignored, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (failure != null) {
                            noteFailure(player, failure);
                        } else if (player.isOnline()) {
                            player.sendMessage(ColorUtils.translate("&aNote removed."));
                            log(player, "NOTE_REMOVE", "Removed note #" + note.getNumericId()
                                    + " for " + note.getTargetName());
                        }
                        if (player.isOnline()) {
                            plugin.getNoteManager().openNotesMenu(player, page);
                        }
                    }));
            return;
        }

        if (!owns(player, note)) {
            player.sendMessage(ColorUtils.translate("&cYou can only complete your own notes."));
            return;
        }

        UUID playerId = player.getUniqueId();
        UUID pending = completionConfirmation.get(playerId);
        if (pending == null || !pending.equals(note.getId())) {
            completionConfirmation.put(playerId, note.getId());
            player.sendMessage(ColorUtils.translate("&eShift+Left-Click again to mark this note as COMPLETED."));
            return;
        }
        completionConfirmation.remove(playerId);

        plugin.getNoteManager().completeNote(note.getId(), player.getName(), isAdmin(player))
                .whenComplete((completed, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                    if (failure != null) {
                        noteFailure(player, failure);
                        if (player.isOnline()) {
                            plugin.getNoteManager().openNotesMenu(player, page);
                        }
                        return;
                    }
                    if (player.isOnline()) {
                        player.sendMessage(ColorUtils.translate("&aNote marked as COMPLETED."));
                        log(player, "NOTE_COMPLETED", "Completed note #" + completed.getNumericId()
                                + " for " + completed.getTargetName());
                    }
                    Player responsible = completed.getStaffName() == null
                            ? null
                            : Bukkit.getPlayerExact(completed.getStaffName());
                    if (responsible != null && responsible.isOnline()
                            && !responsible.getUniqueId().equals(player.getUniqueId())) {
                        responsible.sendMessage(ColorUtils.translate("&aYour note #" + completed.getNumericId()
                                + " for " + completed.getTargetName()
                                + " has been marked as COMPLETED by " + player.getName() + "."));
                    }
                    if (player.isOnline()) {
                        plugin.getNoteManager().openNotesMenu(player, page);
                    }
                }));
    }

    /** Right click toggles pending and in progress, or asks the owner to hand the case over. */
    private void rightClick(Player player, Note note, int page, boolean shift) {
        if (note.getStaffName() != null && note.getStaffName().equals(player.getName())) {
            if (shift) {
                player.sendMessage(plugin.getConfigManager().getMessage("general.self-action-error"));
                return;
            }
            Note.NoteStatus next = note.getStatus() == Note.NoteStatus.IN_PROGRESS
                    ? Note.NoteStatus.PENDING
                    : Note.NoteStatus.IN_PROGRESS;
            plugin.getNoteManager().setStatus(note.getId(), next, player.getName(), isAdmin(player))
                    .whenComplete((updated, failure) -> Bukkit.getScheduler().runTask(plugin, () -> {
                        if (failure != null) {
                            noteFailure(player, failure);
                        } else if (player.isOnline()) {
                            player.sendMessage(ColorUtils.translate("&aNote status updated."));
                        }
                        if (player.isOnline()) {
                            plugin.getNoteManager().openNotesMenu(player, page);
                        }
                    }));
            return;
        }

        if (!shift) {
            return;
        }

        Player owner = note.getStaffName() == null ? null : Bukkit.getPlayer(note.getStaffName());
        if (owner == null || !owner.isOnline()) {
            player.sendMessage(plugin.getConfigManager().getMessage(
                    "notes.request.owner-offline",
                    "&cNote owner is offline. Cannot send request."
            ));
            return;
        }

        plugin.getNoteManager().addRequest(owner.getUniqueId(), player.getUniqueId(), note.getId());

        player.sendMessage(plugin.getConfigManager().getMessage(
                "note-request-sent",
                "You sent a request to %craftersstaff_staff% for case #%craftersstaff_id%."
        ).replace("%craftersstaff_staff%", owner.getName())
                .replace("%craftersstaff_id%", String.valueOf(note.getNumericId())));

        owner.sendMessage(plugin.getConfigManager().getMessage(
                "note-request-received",
                "Staff %craftersstaff_staff% sent a request for your case. Use /note accept or /note deny ."
        ).replace("%craftersstaff_staff%", player.getName()));

        owner.sendMessage(plugin.getConfigManager().getMessage(
                "notes.request.hint",
                "&7Type &6/note accept &7to approve."
        ));
    }

    /** Author or admin: the same rule the core applies before it writes. */
    private boolean owns(Player player, Note note) {
        return (note.getStaffName() != null && note.getStaffName().equals(player.getName()))
                || com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.note.admin");
    }

    private boolean isAdmin(Player player) {
        return com.craftersstaff.plugin.utils.CommandPermissions.has(player, "craftersstaff.note.admin");
    }

    /** Audit lines are fire and forget: a slow database must not delay a click. */
    private void log(Player actor, String action, String details) {
        RecordsClient client = plugin.getRecords();
        if (client != null) {
            client.logAction(actor.getUniqueId(), actor.getName(), action, details);
        }
    }

    private String nameOf(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        String name = online != null ? online.getName() : Bukkit.getOfflinePlayer(uuid).getName();
        return name == null || name.isEmpty() ? "Unknown" : name;
    }

    private String timestamp() {
        return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new Date());
    }

    /**
     * Maps a core rejection onto the message this plugin already ships.
     *
     * <p>The codes are the contract of {@code records.rs}; the text stays in {@code messages.yml}
     * or, when there is no key for it, in the fallback of {@code getMessage}.</p>
     */
    private void noteFailure(CommandSender receiver, Throwable failure) {
        Throwable cause = failure instanceof CompletionException && failure.getCause() != null
                ? failure.getCause()
                : failure;
        if (cause instanceof RecordsException) {
            RecordsException rejection = (RecordsException) cause;
            switch (rejection.code()) {
                case "records.self-note":
                    receiver.sendMessage(plugin.getConfigManager().getMessage("notes.self-note-error", "&cYou cannot add a note to yourself."));
                    return;
                case "records.empty-target":
                    receiver.sendMessage(ColorUtils.translate("&cYou must name the player this note belongs to."));
                    return;
                case "records.empty-content":
                case "records.too-long":
                    receiver.sendMessage(ColorUtils.translate("&cThat note is empty or too long."));
                    return;
                case "records.not-found":
                    receiver.sendMessage(plugin.getConfigManager().getMessage("notes.request.exists-error", "&cNote no longer exists."));
                    return;
                case "records.not-owner":
                    receiver.sendMessage(ColorUtils.translate("&cYou can only change your own notes."));
                    return;
                case "records.note-closed":
                    receiver.sendMessage(ColorUtils.translate("&cThat note is already completed."));
                    return;
                case "records.bad-status":
                    receiver.sendMessage(ColorUtils.translate("&cThat status does not exist."));
                    return;
                default:
                    break;
            }
        }
        Throwable causeForLog = cause == null ? failure : cause;
        ConsoleUtil.warn(plugin, "A note operation failed: " + causeForLog.getMessage());
        receiver.sendMessage(ColorUtils.translate("&cThe notes database is not available right now."));
    }
}

