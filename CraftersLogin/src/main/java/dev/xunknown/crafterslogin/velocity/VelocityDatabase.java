package dev.xunknown.crafterslogin.velocity;

/**
 * Marker interface for the Velocity storage backend (backed natively by CraftersGate Rust store).
 */
public interface VelocityDatabase {

    boolean isConnected();

    ProxyRustLoginBridge getBridge();

    default void close() {}
}
