package com.craftersstaff.plugin.listeners;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;

/**
 * Feeds every "a frozen player tried to do something" event to the core.
 *
 * <p>Each handler reads the local mirror first. The mirror is written only by the core, so it can
 * never grant permission: it just avoids a round trip for the overwhelming majority of events,
 * which belong to players who were never frozen.</p>
 */
public class FreezeListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public FreezeListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (!plugin.getLocalState().isFrozen(player.getUniqueId())) {
            return;
        }
        if (!vetoed(GateWire.StaffEvent.MOVE, player)) {
            return;
        }
        // The core already holds both positions in this event, so it answers without effect and
        // the listener restores them: position and camera lock in one assignment.
        if (event.getFrom().getX() != event.getTo().getX()
                || event.getFrom().getY() != event.getTo().getY()
                || event.getFrom().getZ() != event.getTo().getZ()
                || event.getFrom().getYaw() != event.getTo().getYaw()
                || event.getFrom().getPitch() != event.getTo().getPitch()) {
            event.setTo(event.getFrom());
        }
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (vetoed(GateWire.StaffEvent.INTERACT, event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockBreak(BlockBreakEvent event) {
        if (vetoed(GateWire.StaffEvent.BLOCK_BREAK, event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onBlockPlace(BlockPlaceEvent event) {
        if (vetoed(GateWire.StaffEvent.BLOCK_PLACE, event.getPlayer())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (vetoed(GateWire.StaffEvent.DAMAGE_TAKEN, player)) {
            event.setCancelled(true); // A frozen player takes no damage.
        }
    }

    @EventHandler
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player player)) {
            return;
        }
        // The core also answers with the "you cannot attack while frozen" notice, applied by the
        // actuator, which is why the cancel and the message never drift apart.
        if (vetoed(GateWire.StaffEvent.DAMAGE_DEALT, player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        GateDecision decision = dispatch(GateWire.StaffEvent.COMMAND, player, event.getMessage());
        if (decision != null && !decision.allowed()) {
            event.setCancelled(true);
        }
    }

    private boolean vetoed(int kind, Player player) {
        GateDecision decision = dispatch(kind, player, null);
        return decision != null && !decision.allowed();
    }

    /**
     * Sends one event to the core, or returns {@code null} when there is nothing to ask.
     *
     * <p>A player the mirror knows is not frozen cannot be affected by any rule in this listener,
     * so the round trip is skipped.</p>
     */
    private GateDecision dispatch(int kind, Player player, String detail) {
        StaffGate gate = plugin.getStaffGate();
        if (gate == null || !plugin.getLocalState().isFrozen(player.getUniqueId())) {
            return null;
        }
        int flags = gate.flags(player);
        var envelope = detail == null
                ? StaffEnvelopes.bare(kind, player.getUniqueId(), flags)
                : StaffEnvelopes.command(player.getUniqueId(), flags, detail);
        return gate.dispatch(envelope);
    }
}
