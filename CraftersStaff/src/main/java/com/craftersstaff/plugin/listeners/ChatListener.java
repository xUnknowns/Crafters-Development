package com.craftersstaff.plugin.listeners;

import com.craftersgate.api.wire.GateDecision;
import com.craftersstaff.plugin.CraftersStaffPlugin;
import com.craftersstaff.plugin.gate.StaffEnvelopes;
import com.craftersstaff.plugin.gate.StaffGate;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerChatEvent;

/**
 * Routes one chat line through the core.
 *
 * <p>Three rules can claim a message and they are checked in the same order the previous build
 * used: a frozen player talks only to whoever froze them, a staff member bound to a frozen player
 * talks to both, and staff-chat mode broadcasts to the staff channel. The core knows which one
 * applies; the listener only cancels when the verdict says so.</p>
 */
@SuppressWarnings("deprecation")
public class ChatListener implements Listener {

    private final CraftersStaffPlugin plugin;

    public ChatListener(CraftersStaffPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onChat(AsyncPlayerChatEvent event) {
        Player player = event.getPlayer();
        StaffGate gate = plugin.getStaffGate();
        if (gate == null) {
            return;
        }
        if (!mayBeRouted(player)) {
            return;
        }

        GateDecision decision = gate.dispatch(StaffEnvelopes.chat(
                player.getUniqueId(), gate.flags(player), event.getMessage(), player.getName()));
        if (!decision.allowed()) {
            event.setCancelled(true);
        }
    }

    /**
     * True when any of the three rules could apply to this speaker.
     *
     * <p>Reading the mirror here keeps an ordinary player's chat free of a native round trip;
     * the mirror is fed by the core, so a listener can only ever skip a decision the core would
     * have allowed.</p>
     */
    private boolean mayBeRouted(Player player) {
        var state = plugin.getLocalState();
        if (state.isFrozen(player.getUniqueId())) {
            return true;
        }
        if (state.chatTargetOf(player.getUniqueId()) != null) {
            return true;
        }
        return state.inStaffChat(player.getUniqueId());
    }
}
