package com.craftersgate.proxy;

import java.util.Collection;
import java.util.UUID;

/**
 * What the proxy platform has to provide for {@link ProxyGate}, and nothing else.
 *
 * <p>Velocity and BungeeCord do not share a single class, so every platform difference is reduced
 * to these seven methods: where a player is, how to send bytes on their connection, and who is
 * online. Everything above this line - the core, the decisions, the routing - is written once and
 * compiled against both.</p>
 *
 * <p>Every method must be safe to call for an offline or unknown player: a player can disconnect
 * between the decision and the delivery, and that is a normal event, not an error.</p>
 */
public interface ProxyTransport {

    /** {@code velocity} or {@code bungee}, for the startup banner and logs. */
    String platform();

    /** Uuids of every player currently connected to the network. */
    Collection<UUID> onlinePlayers();

    /** {@code true} when the player is still connected. */
    boolean isOnline(UUID player);

    /** Name of the backend the player is on, or {@code null} when unknown. */
    String serverOf(UUID player);

    /**
     * Sends a frame down the player's connection. Backends receive it through the plugin messaging
     * channel, which is why a connected player is required.
     */
    void send(UUID player, byte[] frame);

    /** Permission check without touching a Bukkit object; {@code false} for unknown players. */
    boolean hasPermission(UUID player, String permission);

    /** Player name for a log line, or {@code null} when the player is gone. */
    String nameOf(UUID player);
}
