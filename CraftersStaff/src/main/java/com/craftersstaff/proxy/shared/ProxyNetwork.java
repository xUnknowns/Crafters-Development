package com.craftersstaff.proxy.shared;

import java.util.Collection;
import java.util.UUID;

/**
 * The slice of a proxy the command bridge needs.
 *
 * <p>Velocity and BungeeCord expose the same ideas with different types, so the bridge talks to
 * this interface and each platform supplies a two-dozen-line adapter. Keeping it this small is
 * deliberate: anything richer would leak one proxy's API into shared code.</p>
 */
public interface ProxyNetwork {

    /** Every player connected to the proxy, on any backend. */
    Collection<UUID> onlinePlayers();

    /** Current name of a player, or an empty string when it is no longer known. */
    String nameOf(UUID player);

    /** Case-insensitive lookup across the whole network, or {@code null}. */
    UUID findOnline(String name);

    /** Name of the backend hosting the player, or {@code null} when it is not connected. */
    String serverOf(UUID player);

    /** Sends one raw payload to a named backend. */
    boolean sendToServer(String server, byte[] payload);

    /** Sends a payload to whatever backend currently hosts the player. */
    boolean sendToPlayerServer(UUID player, byte[] payload);

    /** Delivers a short technical notice to a player, if it is still online. */
    void notify(UUID player, String message);

    void info(String message);

    void warn(String message);
}
