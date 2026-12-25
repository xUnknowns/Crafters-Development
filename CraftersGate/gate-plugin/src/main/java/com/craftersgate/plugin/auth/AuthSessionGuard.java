package com.craftersgate.plugin.auth;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateArg;
import com.craftersgate.api.wire.GateWire;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.AsyncPlayerChatEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Network-wide session lock enforced natively by CraftersGate on Paper/Purpur backends.
 *
 * <p>In Standalone mode, CraftersLogin instructs this guard via {@link GateWire.LoginEffect#AUTH_STATE}.
 * In Proxy mode, CraftersGate Proxy propagates {@link GateWire.LoginEffect#AUTH_STATE} over the
 * binary {@code craftersgate:bus} channel so every backend blocks {@code PENDING_AUTH} sessions
 * instantaneously even when CraftersLogin is only installed on the proxy.</p>
 */
public final class AuthSessionGuard implements Listener, GateEffectHandler {

    private final Map<UUID, Boolean> authStates = new ConcurrentHashMap<>();
    private volatile boolean enforced;
    private volatile Set<String> allowedCommands = defaultAllowedCommands();

    private AuthSessionGuard() {}

    public static AuthSessionGuard install(Plugin plugin) {
        Objects.requireNonNull(plugin, "plugin");
        AuthSessionGuard guard = new AuthSessionGuard();
        Bukkit.getPluginManager().registerEvents(guard, plugin);
        return guard;
    }

    @Override
    public int kind() {
        return GateWire.LoginEffect.AUTH_STATE;
    }

    @Override
    public void apply(GateEffectContext context) {
        boolean authenticated = integerArg(context, 0) != 0;
        boolean nextEnforced = integerArg(context, 1) != 0;
        String allowedCsv = textArg(context, 2);

        this.enforced = nextEnforced;
        if (!allowedCsv.isBlank()) {
            Set<String> parsed = new LinkedHashSet<>();
            for (String token : allowedCsv.split(",")) {
                String clean = token.trim().toLowerCase(Locale.ROOT);
                if (!clean.isEmpty()) {
                    parsed.add(clean.startsWith("/") ? clean : "/" + clean);
                }
            }
            if (!parsed.isEmpty()) {
                this.allowedCommands = Collections.unmodifiableSet(parsed);
            }
        }

        if (context.subject() != null && (context.subject().getMostSignificantBits() != 0L
                || context.subject().getLeastSignificantBits() != 0L)) {
            authStates.put(context.subject(), authenticated);
        }
    }

    public boolean isEnforced() {
        return enforced;
    }

    /**
     * Returns {@code true} when auth enforcement is active and the player is still {@code PENDING_AUTH}
     * (either explicitly marked unauthenticated or awaiting proxy handshake confirmation).
     */
    public boolean isPendingAuth(Player player) {
        if (player == null || !enforced) {
            return false;
        }
        if (player.hasPermission("crafterslogin.bypass")) {
            return false;
        }
        return !Boolean.TRUE.equals(authStates.get(player.getUniqueId()));
    }

    public void markPendingOnBackendJoin(UUID uuid) {
        if (enforced && uuid != null) {
            authStates.putIfAbsent(uuid, false);
        }
    }

    public void clear(UUID uuid) {
        if (uuid != null) {
            authStates.remove(uuid);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onMove(PlayerMoveEvent event) {
        if (!isPendingAuth(event.getPlayer()) || event.getTo() == null) {
            return;
        }
        if (event.getFrom().getX() != event.getTo().getX()
                || event.getFrom().getZ() != event.getTo().getZ()) {
            event.setTo(event.getFrom());
        }
    }

    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onChat(AsyncPlayerChatEvent event) {
        if (isPendingAuth(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if (!isPendingAuth(event.getPlayer())) {
            return;
        }
        String raw = event.getMessage().toLowerCase(Locale.ROOT).trim();
        int space = raw.indexOf(' ');
        String head = space > 0 ? raw.substring(0, space) : raw;
        int colon = head.indexOf(':');
        if (colon > 0 && colon + 1 < head.length()) {
            head = "/" + head.substring(colon + 1);
        }
        if (!allowedCommands.contains(head)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (isPendingAuth(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockBreak(BlockBreakEvent event) {
        if (isPendingAuth(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (isPendingAuth(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player player && isPendingAuth(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player player && isPendingAuth(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (isPendingAuth(event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player player && isPendingAuth(player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        authStates.remove(event.getPlayer().getUniqueId());
    }

    private static long integerArg(GateEffectContext ctx, int index) {
        if (index >= ctx.effect().args().size()) return 0L;
        return ctx.effect().args().get(index) instanceof GateArg.Long l ? l.value() : 0L;
    }

    private static String textArg(GateEffectContext ctx, int index) {
        if (index >= ctx.effect().args().size()) return "";
        return ctx.effect().args().get(index) instanceof GateArg.Text t ? t.value() : "";
    }

    private static Set<String> defaultAllowedCommands() {
        return Set.copyOf(Arrays.asList(
                "/login", "/l", "/register", "/reg",
                "/2fa", "/securityanswer", "/setsecurityanswer"));
    }
}
