package com.craftersstaff.plugin.listeners;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateWire;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetEvent;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * Captures the three Bukkit events the vanish rules need and asks the core about each.
 *
 * <p>Nothing here decides anything: the core answers whether a pickup or a mob target is
 * suppressed, and the join path only reports that a player arrived so the core can resend the
 * current visibility state.</p>
 */
public class VanishListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public VanishListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        StaffGate gate = plugin.getStaffGate();
        if (gate == null) {
            return;
        }

        // Two effects come back: hide every vanished player from the newcomer, and hide the
        // newcomer if they themselves rejoined while vanished.
        gate.dispatch(StaffEnvelopes.named(
                GateWire.StaffEvent.PLAYER_JOIN, player.getUniqueId(), gate.flags(player), player.getName()));
    }

    @EventHandler
    public void onEntityTarget(EntityTargetEvent event) {
        if (!(event.getTarget() instanceof Player player)) {
            return;
        }
        if (vetoed(GateWire.StaffEvent.MOB_TARGET, player)) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onPickupItem(EntityPickupItemEvent event) {
        if (!(event.getEntity() instanceof Player player)) {
            return;
        }
        if (vetoed(GateWire.StaffEvent.PICKUP, player)) {
            event.setCancelled(true);
        }
    }

    /**
     * Asks the core whether this player may keep doing what they are doing.
     *
     * <p>The cache filter keeps a vanished player from costing a round trip on every pickup while
     * they are the only ones the rule can apply to; the verdict itself is always the core's.</p>
     */
    private boolean vetoed(int kind, Player player) {
        StaffGate gate = plugin.getStaffGate();
        if (gate == null || !plugin.getLocalState().isVanished(player.getUniqueId())) {
            return false;
        }
        GateDecision decision = gate.dispatch(
                StaffEnvelopes.bare(kind, player.getUniqueId(), gate.flags(player)));
        return !decision.allowed();
    }
}
