package dev.xunknown.craftersban.managers;

import com.craftersgate.api.wire.GateDecision;
import com.google.inject.Inject;
import dev.xunknown.craftersban.CraftersBan;
import dev.xunknown.craftersban.gate.BanEnvelopes;
import dev.xunknown.craftersban.gate.BanGate;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Delegates shadow-ban state to CraftersGate's Rust {@code BanState}.
 */
public class ShadowBanManager {

    private final CraftersBan plugin;
    private final Set<UUID> shadowBannedPlayers = ConcurrentHashMap.newKeySet();

    @Inject
    public ShadowBanManager(CraftersBan plugin) {
        this.plugin = plugin;
    }

    /** Checks if a player is currently shadow-banned (backed by Rust {@code CHECK_CHAT}). */
    public boolean isShadowBanned(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        BanGate gate = plugin.getBanGate();
        if (gate != null) {
            GateDecision decision = gate.send(BanEnvelopes.checkChat(uuid, "", true, false));
            return !decision.allowed() && "ban.shadowban.chat".equals(decision.reason());
        }
        return shadowBannedPlayers.contains(uuid);
    }

    /** Adds a player to the Rust shadow-ban state. */
    public boolean addShadowBan(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        boolean wasActive = isShadowBanned(uuid);
        BanGate gate = plugin.getBanGate();
        if (gate != null) {
            gate.send(BanEnvelopes.setShadowban(uuid, true, "", ""));
        }
        shadowBannedPlayers.add(uuid);
        return !wasActive;
    }

    /** Removes a player from the Rust shadow-ban state. */
    public boolean removeShadowBan(UUID uuid) {
        if (uuid == null) {
            return false;
        }
        boolean wasActive = isShadowBanned(uuid);
        BanGate gate = plugin.getBanGate();
        if (gate != null) {
            gate.send(BanEnvelopes.setShadowban(uuid, false, "", ""));
        }
        shadowBannedPlayers.remove(uuid);
        return wasActive;
    }
}
