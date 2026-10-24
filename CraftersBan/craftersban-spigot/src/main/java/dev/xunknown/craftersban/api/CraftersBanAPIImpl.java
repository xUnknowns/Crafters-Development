package dev.xunknown.craftersban.api;

import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.core.models.PunishmentImpl;
import dev.xunknown.craftersban.events.PlayerPrePunishEvent;
import dev.xunknown.craftersban.events.PlayerPunishEvent;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

/**
 * Internal implementation of {@link CraftersBanAPI}.
 *
 * <p>Package-private by design — consumers should only depend on the
 * {@link CraftersBanAPI} interface obtained via Bukkit's
 * {@link org.bukkit.plugin.ServicesManager}.
 *
 * <p>All DB operations run asynchronously. Main-thread events are dispatched
 * via {@link Bukkit#getScheduler()} to stay Bukkit-compliant.
 */
public final class CraftersBanAPIImpl implements CraftersBanAPI {

    private static final UUID CONSOLE_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    private final CraftersBan          plugin;
    private final PunishmentRepository db;

    @Inject
    public CraftersBanAPIImpl(CraftersBan plugin) {
        this.plugin = plugin;
        this.db     = plugin.getPunishmentRepository();
    }

    // =========================================================================
    //  getProfile
    // =========================================================================

    @Override
    public CompletableFuture<PunishmentProfile> getProfile(UUID uuid) {
        return CompletableFuture.supplyAsync(() -> {
            Punishment activeBan  = db.getActivePunishment(uuid, PunishmentType.BAN);
            Punishment activeMute = db.getActivePunishment(uuid, PunishmentType.MUTE);

            List<Punishment> warnings = db.getPlayerPunishments(uuid, PunishmentType.WARN, 1, 50)
                .stream()
                .filter(p -> p.isActive())
                .collect(Collectors.toList());

            List<Punishment> history = db.getPlayerHistory(uuid, 1, 100);

            String name = history.isEmpty() ? null : history.get(0).getName();
            if (name == null) {
                var data = db.getPlayerData(uuid.toString());
                name = data != null ? data.getName() : "Unknown";
            }

            return new PunishmentProfile(uuid, name, activeBan, activeMute, warnings, history);
        });
    }

    // =========================================================================
    //  isActivePunishment
    // =========================================================================

    @Override
    public CompletableFuture<Boolean> isActivePunishment(UUID uuid, PunishmentType type) {
        return CompletableFuture.supplyAsync(() -> {
            if (type == PunishmentType.WARN) {
                return db.getPlayerPunishments(uuid, PunishmentType.WARN, 1, 1)
                    .stream().anyMatch(p -> p.isActive());
            }
            Punishment p = db.getActivePunishment(uuid, type);
            return p != null && p.isActive();
        });
    }

    // =========================================================================
    //  dispatchPunishment
    // =========================================================================

    @Override
    public CompletableFuture<PunishmentResult> dispatchPunishment(PunishmentRequest request) {
        CompletableFuture<PunishmentResult> future = new CompletableFuture<>();

        long now = request.getStartDate(); // Retroactive support via request

        // Build the concrete PunishmentImpl (mutable, from core module)
        PunishmentImpl punishment = new PunishmentImpl();
        punishment.setUuid(request.getTargetUuid());
        punishment.setName(request.getTargetName() != null ? request.getTargetName() : "Unknown");
        punishment.setType(request.getType());
        punishment.setReason(request.getReason());
        punishment.setStaffUuid(request.getExecutorUuid() != null ? request.getExecutorUuid() : CONSOLE_UUID);
        punishment.setStaffName(request.getExecutorName());
        punishment.setServer(request.getServer() != null
            ? request.getServer()
            : plugin.getConfigManager().getServerName());
        punishment.setDuration(request.getDuration());
        punishment.setStart(now);
        punishment.setEnd(request.isPermanent() ? -1L : now + request.getDuration());
        punishment.setActive(true);
        punishment.setSilent(request.isSilent());

        ConsoleCommandSender consoleSender = Bukkit.getConsoleSender();

        // Fire PlayerPrePunishEvent on main thread (cancelable)
        Bukkit.getScheduler().runTask(plugin, () -> {
            PlayerPrePunishEvent preEvent = new PlayerPrePunishEvent(punishment, consoleSender);
            Bukkit.getPluginManager().callEvent(preEvent);

            if (preEvent.isCancelled()) {
                future.complete(PunishmentResult.failure(
                    PunishmentResult.FailureReason.CANCELLED_BY_EVENT,
                    preEvent.getCancelReason()
                ));
                return;
            }

            // Insert to DB asynchronously
            Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> {
                try {
                    int nextTypeId = db.getNextTypeId(punishment.getType(), punishment.isPermanent());
                    punishment.setTypeId(nextTypeId);

                    int id = db.insert(punishment);
                    punishment.setId(id);

                    // Fire post-event (non-cancelable, async-safe)
                    PlayerPunishEvent postEvent = new PlayerPunishEvent(punishment, consoleSender, false);
                    Bukkit.getPluginManager().callEvent(postEvent);

                    future.complete(PunishmentResult.success(punishment));

                } catch (Exception e) {
                    plugin.getLogger().severe("[API] DB error in dispatchPunishment: " + e.getMessage());
                    future.complete(PunishmentResult.failure(
                        PunishmentResult.FailureReason.DATABASE_ERROR,
                        "A database error occurred. Check console for details."
                    ));
                }
            });
        });

        return future;
    }

    // =========================================================================
    //  revokeActivePunishment
    // =========================================================================

    @Override
    public CompletableFuture<PunishmentResult> revokeActivePunishment(
            UUID targetUuid, PunishmentType type, UUID revokerUuid, String revokerName) {
        return CompletableFuture.supplyAsync(() -> {
            Punishment active = db.getActivePunishment(targetUuid, type);
            if (active == null || !active.isActive()) {
                return PunishmentResult.failure(
                    PunishmentResult.FailureReason.NOT_ACTIVE,
                    "No active " + type.name().toLowerCase() + " found for that player."
                );
            }

            UUID   resolvedRevoker = revokerUuid != null ? revokerUuid : CONSOLE_UUID;
            String resolvedName    = revokerName  != null ? revokerName  : "CONSOLE";

            try {
                db.deactivate(active.getId(), resolvedRevoker, resolvedName);
            } catch (Exception e) {
                plugin.getLogger().severe("[API] DB error in revokeActivePunishment: " + e.getMessage());
                return PunishmentResult.failure(
                    PunishmentResult.FailureReason.DATABASE_ERROR,
                    "A database error occurred. Check console for details."
                );
            }

            // Fire post-revoke event (non-cancelable)
            PlayerPunishEvent postEvent = new PlayerPunishEvent(active, Bukkit.getConsoleSender(), true);
            Bukkit.getPluginManager().callEvent(postEvent);

            return PunishmentResult.success(active);
        });
    }

    // =========================================================================
    //  Meta
    // =========================================================================

    @Override
    public String getPluginVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean isLocalDatabase() {
        return plugin.getConfigManager().isLocalDatabase();
    }

    // =========================================================================
    //  External Integrations
    // =========================================================================

    @Override
    public CompletableFuture<PunishmentResult> processExternalForm(String formPayload) {
        return dev.xunknown.craftersban.utils.ExternalFormParser.parseForm(formPayload, plugin.getConfigManager())
            .thenCompose(this::dispatchPunishment)
            .exceptionally(ex -> {
                String msg = ex.getCause() != null ? ex.getCause().getMessage() : ex.getMessage();
                plugin.getLogger().warning("[API] External form rejected: " + msg);
                return PunishmentResult.failure(
                    PunishmentResult.FailureReason.DATABASE_ERROR,
                    msg
                );
            });
    }
}
