package dev.xunknown.craftersban.proxy;

import dev.xunknown.craftersban.api.models.Punishment;

/**
 * Immutable result produced by {@link ProxyCoordinator#processInboundFull}.
 * <p>
 * The bootstrap (Bungee / Velocity) uses this to:
 * <ol>
 *   <li>Forward {@link #forwardPayload} to all other backend servers.</li>
 *   <li>If {@link #kickTarget} is non-null, disconnect the player directly
 *       at proxy level – regardless of which backend they are on.</li>
 * </ol>
 */
public final class ProxyKickResult {

    /** Bytes to broadcast to every backend server, or {@code null} if nothing should be forwarded. */
    public final byte[] forwardPayload;

    /**
     * The punishment that triggered a network-wide kick, or {@code null} if no
     * proxy-level kick is required (e.g. mutes, warns, bans with kick disabled).
     */
    public final Punishment kickTarget;

    /**
     * {@code true} when {@link #kickTarget} is an IP-BAN and all players sharing
     * that IP should be disconnected.
     */
    public final boolean kickByIp;

    public ProxyKickResult(byte[] forwardPayload, Punishment kickTarget, boolean kickByIp) {
        this.forwardPayload = forwardPayload;
        this.kickTarget     = kickTarget;
        this.kickByIp       = kickByIp;
    }

    /** Convenience factory – no kick needed. */
    public static ProxyKickResult forwardOnly(byte[] payload) {
        return new ProxyKickResult(payload, null, false);
    }

    /** Convenience factory – kick by UUID. */
    public static ProxyKickResult withUuidKick(byte[] payload, Punishment punishment) {
        return new ProxyKickResult(payload, punishment, false);
    }

    /** Convenience factory – kick every player matching the punishment IP. */
    public static ProxyKickResult withIpKick(byte[] payload, Punishment punishment) {
        return new ProxyKickResult(payload, punishment, true);
    }

    /** Whether the proxy should perform an active disconnect. */
    public boolean shouldKick() {
        return kickTarget != null;
    }
}
