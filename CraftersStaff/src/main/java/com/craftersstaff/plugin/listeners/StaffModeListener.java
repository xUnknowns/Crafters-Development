package com.craftersstaff.plugin.listeners;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEnvelope;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
import com.craftersstaff.plugin.gate.StaffReasons;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * The staff-mode protections, as the core sees them.
 *
 * <p>Every handler below follows the same three steps: check the player is on duty, send one
 * envelope describing what they tried to do, and apply the verdict. Nothing here reads
 * {@code config.yml} to decide anything - the switches live in the core, which received them from
 * {@code MODE_CONFIG} - and nothing here knows what the whitelist contains.</p>
 *
 * <p>The staff items are the exception, because they are actions rather than protections: freezing,
 * inspecting an inventory or teleporting is Java work with a Bukkit API behind it. They still run
 * only while on duty, which is the condition the core publishes.</p>
 */
public class StaffModeListener implements Listener {

    /** How long a cancelled interaction is ignored, to swallow the client's retry. */
    private static final long SUPPRESS_MILLIS = 300L;

    private final CraftersStaffPlugin plugin;
    private final Random random = new Random();
    private final Map<UUID, Long> suppressUntil = new HashMap<>();

    public StaffModeListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    // -------------------------------------------------------------------------------------------
    // Staff items
    // -------------------------------------------------------------------------------------------

    @EventHandler
    public void onPlayerInteractEntity(PlayerInteractEntityEvent event) {
        Player player = event.getPlayer();
        if (!onDuty(player) || suppressed(player)) {
            return;
        }
        if (!(event.getRightClicked() instanceof Player target)) {
            return;
        }
        // One call per click: the off hand and the main hand both fire this event.
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
            return;
        }

        String id = staffItemId(player.getInventory().getItemInMainHand());
        if (id == null) {
            return;
        }

        if ("freeze".equals(id)) {
            event.setCancelled(true);
            boolean frozen = !plugin.getStaffManager().isFrozen(target);
            if (frozen) {
                plugin.getStaffManager().setFrozen(target, true, player.getName());
                player.sendMessage(plugin.getConfigManager().getMessage("freeze.frozen")
                        .replace("%craftersstaff_target%", target.getName()));
            } else {
                plugin.getStaffManager().setFrozen(target, false);
                player.sendMessage(plugin.getConfigManager().getMessage("freeze.unfrozen")
                        .replace("%craftersstaff_target%", target.getName()));
            }
        } else if ("inspector".equals(id)) {
            event.setCancelled(true);
            player.openInventory(target.getInventory());
        } else if ("enderchest".equals(id)) {
            event.setCancelled(true);
            player.openInventory(target.getEnderChest());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        Player player = event.getPlayer();
        if (!onDuty(player)) {
            return;
        }
        if (suppressed(player)) {
            event.setCancelled(true);
            return;
        }

        useStaffItem(event);

        Action action = event.getAction();
        if (action == Action.RIGHT_CLICK_BLOCK && event.getClickedBlock() != null
                && event.getClickedBlock().getState() instanceof Container container) {
            GateDecision decision = decide(StaffEnvelopes.modeInteract(
                    player.getUniqueId(), flags(player), true));
            if (!decision.allowed()) {
                event.setCancelled(true);
                // The silent rule means "open it, but without the sound and the animation".
                if (StaffReasons.CHEST_SILENT.equals(decision.reason())) {
                    player.openInventory(container.getInventory());
                }
            }
        }

        if (action == Action.PHYSICAL && !decide(StaffEnvelopes.modePhysical(
                player.getUniqueId(), flags(player))).allowed()) {
            event.setCancelled(true);
        }
    }

    /** The staff items: visible feedback and movement, not protections. */
    private void useStaffItem(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (item == null || !item.hasItemMeta()) {
            return;
        }
        String id = staffItemId(item);
        if (id == null) {
            return;
        }

        Player player = event.getPlayer();
        Action action = event.getAction();
        boolean clicked = action.name().contains("RIGHT") || action.name().contains("LEFT");

        switch (id) {
            case "vanish" -> {
                if (clicked) {
                    event.setCancelled(true);
                    plugin.getStaffManager().setVanished(
                            player, !plugin.getStaffManager().isVanished(player));
                }
            }
            case "nightvision" -> {
                if (clicked) {
                    event.setCancelled(true);
                    if (player.hasPotionEffect(PotionEffectType.NIGHT_VISION)) {
                        player.removePotionEffect(PotionEffectType.NIGHT_VISION);
                        player.sendMessage(plugin.getConfigManager()
                                .getMessage("staff-mode.nightvision-disabled"));
                    } else {
                        player.addPotionEffect(new PotionEffect(
                                PotionEffectType.NIGHT_VISION, Integer.MAX_VALUE, 0, false, false));
                        player.sendMessage(plugin.getConfigManager()
                                .getMessage("staff-mode.nightvision-enabled"));
                    }
                }
            }
            case "random-tp" -> {
                if (action.name().contains("RIGHT")) {
                    event.setCancelled(true);
                    randomTeleport(player);
                }
            }
            case "compass" -> compass(event, player, action);
            default -> {
                // Not a staff item: let the interaction follow its normal path.
            }
        }
    }

    private void randomTeleport(Player player) {
        if (Bukkit.getOnlinePlayers().size() < 5) {
            player.sendMessage(plugin.getConfigManager().getMessage("random-teleport.no-players")
                    + " (Min 5)");
            return;
        }
        List<Player> candidates = new ArrayList<>(Bukkit.getOnlinePlayers());
        candidates.remove(player);
        if (candidates.isEmpty()) {
            return;
        }
        Player target = candidates.get(random.nextInt(candidates.size()));
        player.teleport(target);
        player.sendMessage(plugin.getConfigManager().getMessage("random-teleport.success")
                .replace("%craftersstaff_target%", target.getName()));
    }

    private void compass(PlayerInteractEvent event, Player player, Action action) {
        event.setCancelled(true);
        if (action == Action.LEFT_CLICK_AIR || action == Action.LEFT_CLICK_BLOCK) {
            try {
                player.teleport(player.getLocation().add(
                        player.getLocation().getDirection().multiply(3)));
            } catch (RuntimeException ignored) {
                // A blocked destination is not worth kicking the player out of the interaction.
            }
        } else if (action == Action.RIGHT_CLICK_AIR || action == Action.RIGHT_CLICK_BLOCK) {
            Block block = player.getTargetBlock(null, 100);
            if (block != null && block.getType() != Material.AIR) {
                player.teleport(block.getLocation().add(0, 1, 0));
            }
        }
    }

    // -------------------------------------------------------------------------------------------
    // Protections
    // -------------------------------------------------------------------------------------------

    @EventHandler(ignoreCancelled = true)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!onDuty(player)) {
            return;
        }
        // The whitelist, the three always-allowed commands and the bypass permission are all
        // resolved by the core; the refusal message is one of its effects.
        if (!decide(StaffEnvelopes.modeCommand(
                player.getUniqueId(), flags(player), event.getMessage())).allowed()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        Player player = event.getPlayer();
        if (!onDuty(player)) {
            return;
        }
        if (!decide(StaffEnvelopes.modeBuild(player.getUniqueId(), flags(player))).allowed()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        Player player = event.getPlayer();
        if (!onDuty(player)) {
            return;
        }
        if (!decide(StaffEnvelopes.modeBuild(player.getUniqueId(), flags(player))).allowed()) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onEntityDamage(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player damager && onDuty(damager)) {
            if (!decide(StaffEnvelopes.modeDamage(damager.getUniqueId(), flags(damager), true))
                    .allowed()) {
                event.setCancelled(true);
                return;
            }
        }
        if (event.getEntity() instanceof Player victim && onDuty(victim)) {
            if (!decide(StaffEnvelopes.modeDamage(victim.getUniqueId(), flags(victim), false))
                    .allowed()) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        Player player = event.getPlayer();
        if (!onDuty(player)) {
            return;
        }
        String id = staffItemId(event.getItemDrop().getItemStack());
        if (!decide(StaffEnvelopes.modeDrop(
                player.getUniqueId(), flags(player), id == null ? "" : id)).allowed()) {
            event.setCancelled(true);
            suppress(player);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        boolean currentIsStaff = isStaffItem(event.getCurrentItem());
        boolean cursorIsStaff = isStaffItem(event.getCursor());
        boolean holderIsSelf = false;
        boolean holderInStaffMode = false;

        Inventory clicked = event.getClickedInventory();
        if (clicked != null && clicked.getHolder() instanceof Player holder) {
            holderIsSelf = holder.equals(player);
            holderInStaffMode = onDuty(holder);
        }

        // No rule can fire when nobody involved is on duty: skip the round trip.
        if (!onDuty(player) && !holderInStaffMode) {
            return;
        }

        if (!decide(StaffEnvelopes.modeInventory(player.getUniqueId(), flags(player),
                currentIsStaff, cursorIsStaff, holderIsSelf, holderInStaffMode)).allowed()) {
            event.setCancelled(true);
            player.updateInventory();
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player) || !onDuty(player)) {
            return;
        }
        if (!decide(StaffEnvelopes.modePickup(player.getUniqueId(), flags(player))).allowed()) {
            event.setCancelled(true);
        }
    }

    // -------------------------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------------------------

    private boolean onDuty(Player player) {
        return player != null && plugin.getStaffManager().isInStaffMode(player);
    }

    private StaffGate gate() {
        return plugin.getStaffGate();
    }

    private int flags(Player player) {
        StaffGate gate = gate();
        return gate == null ? 0 : gate.flags(player);
    }

    /**
     * Sends one envelope and returns the verdict, applying its effects on the way.
     *
     * <p>Without a bridge the answer is "allow": the plugin refuses to start without the core, so
     * this only runs during shutdown, and blocking every event while the server unloads would be
     * worse than letting them through.</p>
     */
    private GateDecision decide(GateEnvelope envelope) {
        StaffGate gate = gate();
        return gate == null ? GateDecision.allow(0L) : gate.dispatch(envelope);
    }

    private boolean isStaffItem(ItemStack item) {
        return item != null && plugin.getStaffManager().isStaffItem(item);
    }

    private String staffItemId(ItemStack item) {
        return item == null ? null : plugin.getStaffManager().getStaffItemId(item);
    }

    private boolean suppressed(Player player) {
        Long until = suppressUntil.get(player.getUniqueId());
        return until != null && until > System.currentTimeMillis();
    }

    private void suppress(Player player) {
        suppressUntil.put(player.getUniqueId(), System.currentTimeMillis() + SUPPRESS_MILLIS);
    }
}
