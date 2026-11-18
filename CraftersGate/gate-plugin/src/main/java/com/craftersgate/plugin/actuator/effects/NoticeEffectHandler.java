package com.craftersgate.plugin.actuator.effects;

import com.craftersgate.api.actuator.GateEffectContext;
import com.craftersgate.api.actuator.GateEffectHandler;
import com.craftersgate.api.wire.GateWire;
import com.craftersgate.plugin.actuator.GateMessages;

import java.util.Objects;

/**
 * Sends a message key to the subject.
 *
 * <p>The only built-in effect: it is the one every policy needs ("you cannot do that"), and it is
 * the one that lets a satellite work before it registers anything of its own.</p>
 *
 * <p>Silent when the subject is offline. There is no queue and no delivery later: a notice about
 * something that already happened is meaningless if the player has left.</p>
 */
public final class NoticeEffectHandler implements GateEffectHandler {

    private final GateMessages messages;

    public NoticeEffectHandler(GateMessages messages) {
        this.messages = Objects.requireNonNull(messages, "messages");
    }

    @Override
    public int kind() {
        return GateWire.EffectKind.NOTICE;
    }

    @Override
    public void apply(GateEffectContext context) {
        String key = context.effect().noticeKey().orElse(null);

        if (key == null) {
            // Wrong payload for this kind: a core bug, not a server condition.
            context.logger().warning("[CraftersGate] NOTICE effect without a text key; skipped.");
            return;
        }

        context.onlinePlayer().ifPresent(player -> player.sendMessage(messages.render(key)));
    }
}
