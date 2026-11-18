package com.craftersgate.api.actuator;

import com.craftersgate.api.wire.GateDecision;
import com.craftersgate.api.wire.GateEffect;
import com.craftersgate.api.wire.GateEnvelope;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * Everything one effect application needs, already resolved.
 *
 * <p>The player is resolved once by the actuator instead of once per handler, and it is
 * {@code null} when the subject left the server between the decision and its application. That
 * window is real: an envelope is evaluated and its effects applied within the same tick, but a
 * quit event can still land first.</p>
 *
 * @param envelope the request that produced the decision
 * @param decision the full decision, for handlers that need the verdict or the reason
 * @param effect   the single effect being applied
 * @param player   the subject, or {@code null} if it is not online; use {@link #onlinePlayer()}
 * @param logger   logger of the plugin that owns the actuator
 */
public record GateEffectContext(
        GateEnvelope envelope,
        GateDecision decision,
        GateEffect effect,
        Player player,
        Logger logger) {

    public GateEffectContext {
        Objects.requireNonNull(envelope, "envelope");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(effect, "effect");
        Objects.requireNonNull(logger, "logger");
    }

    /** Identity of the player this effect is about, whether or not it is still connected. */
    public UUID subject() {
        return envelope.subject();
    }

    /** The subject, present only while it is connected. */
    public Optional<Player> onlinePlayer() {
        return player != null && player.isOnline() ? Optional.of(player) : Optional.empty();
    }
}
