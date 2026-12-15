package dev.xunknown.craftersban.commands;
import com.google.inject.Inject;

import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.api.CraftersBanAPI;
import dev.xunknown.craftersban.api.PunishmentRequest;
import dev.xunknown.craftersban.api.models.PlayerData;

import dev.xunknown.craftersban.managers.MessageManager;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.utils.CommandPermissions;
import dev.xunknown.craftersban.utils.DurationParser;
import dev.xunknown.craftersban.utils.TimeFormatter;
import dev.xunknown.craftersban.utils.UUIDFetcher;

import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/**
 * CraftersBan — BanCommand (v2.0 - Fully Async)
 *
 * <p>Performs all blocking operations (DB lookups, Mojang API calls, inserts) via
 * {@link CompletableFuture} on Bukkit's async thread pool. Only main-thread
 * operations (kick, message dispatch) are scheduled back onto the primary thread.
 */
public class BanCommand implements CommandExecutor {

    private final CraftersBan plugin;
    private final MessageManager messageManager;
    
    private final CraftersBanAPI api;


    
    @Inject
    public BanCommand(CraftersBan plugin) {
        this.plugin = plugin;
        this.messageManager = plugin.getMessageManager();
                this.api = Bukkit.getServicesManager().getRegistration(CraftersBanAPI.class) != null
            ? Bukkit.getServicesManager().getRegistration(CraftersBanAPI.class).getProvider()
            : null;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!CommandPermissions.has(sender, "craftersban.ban")) {
            messageManager.sendComponent(sender, "errors.no-permission");
            return true;
        }

        // ── 1. Parse flags ────────────────────────────────────────────────
        boolean silent = false;
        int argOffset = 0;
        if (args.length > 0 && args[0].equalsIgnoreCase("-s") && CommandPermissions.has(sender, "craftersban.silent")) {
            silent = true;
            argOffset = 1;
        }

        if (args.length - argOffset < 1) {
            messageManager.sendComponent(sender, "errors.usage-ban");
            return true;
        }

        final boolean isSilent = silent;
        final String targetName = args[argOffset];

        if (sender.getName().equalsIgnoreCase(targetName)) {
            messageManager.send(sender, "errors.cannot-punish-self");
            return true;
        }


        // ── 3. Parse duration & reason on main thread (safe, no I/O) ──────
        long parsedDuration = -1L;
        int reasonStart = argOffset + 1;
        if (args.length > argOffset + 1) {
            long d = DurationParser.parse(args[argOffset + 1]);
            if (d != -2L) {
                parsedDuration = d;
                reasonStart = argOffset + 2;
            }
        }

        if (parsedDuration == -1L && !CommandPermissions.has(sender, "craftersban.ban.permanent")) {
            messageManager.sendComponent(sender, "errors.no-permanent-permission");
            return true;
        }

        if (parsedDuration > 0L) {
            long maxDurationMs = plugin.getConfigManager().getMaxDurationMs();
            if (maxDurationMs > 0L && parsedDuration > maxDurationMs
                    && !CommandPermissions.has(sender, "craftersban.bypass.maxduration")) {
                messageManager.sendComponent(sender, "errors.duration-too-long",
                    "%craftersban_max_duration%", TimeFormatter.formatDuration(maxDurationMs));
                return true;
            }
        }

        String rawReason = args.length > reasonStart
            ? String.join(" ", Arrays.copyOfRange(args, reasonStart, args.length))
            : "";

        // Resolve quick-reason ([1], [2], …)
        if (rawReason.matches("\\[\\d+\\]")) {
            int quickId = Integer.parseInt(rawReason.replaceAll("[\\[\\]]", ""));
            String quick = plugin.getConfigManager().getQuickReason(quickId);
            if (quick != null) {
                rawReason = quick;
            } else {
                messageManager.sendComponent(sender, "errors.quick-reason-not-found", "%craftersban_id%", String.valueOf(quickId));
                return true;
            }
        }

        final String finalReason = rawReason.isEmpty()
            ? plugin.getConfigManager().getDefaultReason()
            : rawReason.replaceAll("[\\p{Cntrl}]", "").trim();
        final long finalDuration = parsedDuration;

        // ── 4. Staff info ─────────────────────────────────────────────────
        final UUID staffUuid = sender instanceof Player
            ? ((Player) sender).getUniqueId()
            : null; // null = CONSOLE
        final String staffName = sender.getName();

        // ── 5. Dispatch everything async ──────────────────────────────────
        CompletableFuture.supplyAsync(() -> {
            // 5a. Resolve target UUID (DB lookup, then Mojang API if needed)
            Player targetOnline = Bukkit.getPlayerExact(targetName);
            if (targetOnline != null) {
                return new String[]{ targetOnline.getUniqueId().toString(), targetOnline.getName() };
            }

            PlayerData data = plugin.getPunishmentRepository().getPlayerData(targetName);
            if (data != null) {
                return new String[]{ data.getUuid().toString(), data.getName() };
            }

            // Last resort: Mojang API (blocking, runs on async thread)
            UUID fetched = UUIDFetcher.getUUID(targetName);
            return fetched != null ? new String[]{ fetched.toString(), targetName } : null;

        }).thenAccept(resolved -> {
            if (resolved == null) {
                // Jump back to main thread for sendMessage (safe)
                Bukkit.getScheduler().runTask(plugin, () ->
                    messageManager.sendComponent(sender, "errors.player-not-found", "%craftersban_player%", targetName));
                return;
            }

            UUID targetUuid = UUID.fromString(resolved[0]);
            String resolvedName = resolved[1];

            // 5b. Protection check (sync config read, still on async thread — safe)
            if (plugin.isProtected(resolvedName, sender)) {
                Bukkit.getScheduler().runTask(plugin, () ->
                    messageManager.sendComponent(sender, "errors.protected-player", "%craftersban_player%", resolvedName));
                return;
            }

            // 5c. Already banned? Check cache first, then DB
            Punishment existing = plugin.getPunishmentRepository().getActivePunishment(targetUuid, PunishmentType.BAN);
            if (existing != null && existing.isActive()) {
                final String name = resolvedName;
                Bukkit.getScheduler().runTask(plugin, () ->
                    messageManager.sendComponent(sender, "errors.already-banned", "%craftersban_player%", name));
                return;
            }

            // 5d. Build the request and delegate to the API
            PunishmentRequest request = PunishmentRequest.builder()
                .target(targetUuid)
                .targetName(resolvedName)
                .executor(staffUuid)
                .executorName(staffName)
                .type(PunishmentType.BAN)
                .duration(finalDuration)
                .reason(finalReason)
                .silent(isSilent)
                .server(plugin.getConfigManager().getServerName())
                .build();

            if (api == null) {
                plugin.getLogger().severe("[BanCommand] API not available — ServicesManager registration missing!");
                Bukkit.getScheduler().runTask(plugin, () ->
                    messageManager.sendComponent(sender, "errors.database-error"));
                return;
            }

            // 5e. Apply via API (handles DB insert, cache, events, kick, broadcast)
            api.dispatchPunishment(request).thenAccept(result -> {
                if (!result.isSuccessful()) {
                    Bukkit.getScheduler().runTask(plugin, () ->
                        messageManager.sendComponent(sender, "errors.database-error"));
                    return;
                }

                Punishment ban = result.getPunishment().orElse(null);
                if (ban == null) return;

                String durationText = ban.isPermanent()
                    ? messageManager.getRawString("duration.permanent")
                    : DurationParser.formatDuration(ban.getDuration());

                // All UI feedback must run on the main thread
                Bukkit.getScheduler().runTask(plugin, () -> {
                    // Confirm to executor
                    messageManager.sendComponent(sender, 
                        "ban.executor",
                        "%craftersban_player%", ban.getName(),
                        "%craftersban_reason%", ban.getReason(),
                        "%craftersban_duration%", durationText,
                        "%craftersban_id%", String.valueOf(ban.getTypeId())
                    );

                    // Staff notification
                    Component staffMsg = messageManager.getComponent(
                        "ban.staff-notify",
                        "%craftersban_player%", ban.getName(),
                        "%craftersban_staff%", staffName,
                        "%craftersban_reason%", ban.getReason(),
                        "%craftersban_id%", String.valueOf(ban.getTypeId()),
                        "%craftersban_server%", ban.getServer(),
                        "%craftersban_duration%", durationText,
                        "%craftersban_server_online%", String.valueOf(Bukkit.getOnlinePlayers().size())
                    );
                    for (Player online : Bukkit.getOnlinePlayers()) {
                        if (CommandPermissions.has(online, "craftersban.notify")) {
                            if (!isSilent && online == sender) continue;
                            online.sendMessage(staffMsg);
                        }
                    }

                    // Public announcement on local server and proxy network
                    messageManager.broadcastLocal(
                        "ban.broadcast",
                        isSilent,
                        "%craftersban_player%", ban.getName(),
                        "%craftersban_staff%", staffName,
                        "%craftersban_reason%", ban.getReason(),
                        "%craftersban_duration%", durationText,
                        "%craftersban_id%", String.valueOf(ban.getTypeId()),
                        "%craftersban_server%", ban.getServer()
                    );
                    String proxyBroadcast = messageManager.buildProxyBroadcast(
                        "ban.proxy-broadcast",
                        isSilent,
                        "%craftersban_player%", ban.getName(),
                        "%craftersban_staff%", staffName,
                        "%craftersban_reason%", ban.getReason(),
                        "%craftersban_duration%", durationText,
                        "%craftersban_id%", String.valueOf(ban.getTypeId()),
                        "%craftersban_server%", ban.getServer()
                    );
                    plugin.syncPunishmentApplied(ban, proxyBroadcast, staffMsg, "craftersban.notify");

                    // Kick the player if still online.
                    // Double-check: getPlayer() re-fetches from main-thread registry,
                    // then isOnline() guards against the race condition where the player
                    // disconnects between the async DB write and this runTask() execution.
                    Player onlineTarget = Bukkit.getPlayer(ban.getUuid());
                    if (onlineTarget != null && onlineTarget.isOnline()) {
                        Component kickScreen = messageManager.getKickScreenComponent(
                            ban.isPermanent() ? "ban" : "ban.temp", ban);
                        onlineTarget.kick(kickScreen);
                    } else if (onlineTarget == null) {
                        // Player already disconnected — punishment is in DB, no action needed.
                        plugin.getLogger().fine("[BanCommand] Target " + ban.getName()
                            + " disconnected before kick could be issued (ban #" + ban.getId() + " saved).");
                    }
                });
            });

        }).exceptionally(ex -> {
            plugin.getLogger().severe("[BanCommand] Unhandled async exception: " + ex.getMessage());
            ex.printStackTrace();
            Bukkit.getScheduler().runTask(plugin, () ->
                messageManager.sendComponent(sender, "errors.database-error"));
            return null;
        });

        // ── 6. Return immediately — all work is async ─────────────────────
        return true;
    }
}

