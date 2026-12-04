package com.craftersgate.plugin.natives;

import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Raw JNI declarations for the CraftersGate core.
 *
 * <p>Symbol names are derived from this fully qualified class name and method names, so
 * {@code com.craftersgate.plugin.natives.NativeGate#ping} maps to
 * {@code Java_com_craftersgate_plugin_natives_NativeGate_ping} in
 * {@code gate-core-rust/crates/gate-native/src/lib.rs}. Moving this class means renaming
 * the exports in Rust.</p>
 *
 * <p>Never call these methods directly: use the {@code CraftersGateApi} service so the
 * "library not loaded" case is handled once, in {@link #load(Path)}.</p>
 */
public final class NativeGate {

    private static volatile boolean loaded;

    private NativeGate() {
        throw new AssertionError("No instances.");
    }

    /**
     * Maps the shared library into this JVM.
     *
     * <p>{@code System.load} cannot be undone: the library stays mapped until the JVM exits.
     * Callers therefore load exactly once and treat re-enable as a state reset, not a reload.</p>
     *
     * @param library absolute path to the extracted {@code .dll} / {@code .so}
     * @throws UnsatisfiedLinkError if the file is missing, of the wrong architecture, or a
     *                              required symbol is absent
     */
    public static void load(Path library) {
        if (loaded) {
            return;
        }
        System.load(library.toAbsolutePath().toString());
        loaded = true;
    }

    /**
     * Loads the library without failing, reporting the problem instead.
     *
     * @return {@code true} when the library is mapped and usable
     */
    public static boolean loadQuietly(Path library, Logger logger) {
        return loadQuietly(library, logger::severe);
    }

    /**
     * Same contract as {@link #loadQuietly(Path, Logger)}, for hosts that do not log through
     * {@code java.util.logging} - Velocity wraps slf4j, and the proxy must not pull JUL handler
     * configuration into a server that never asked for it.
     */
    public static boolean loadQuietly(Path library, Consumer<String> error) {
        try {
            load(library);
            return true;
        } catch (Throwable failure) {
            error.accept("Failed to load native library " + library + ": " + failure);
            return false;
        }
    }

    public static boolean isLoaded() {
        return loaded;
    }

    /** Round-trips a greeting through the core. Requires {@link #isLoaded()}. */
    public static native String ping();

    /** Handshake value compiled into the binary. Requires {@link #isLoaded()}. */
    public static native int protocolVersion();

    /**
     * Configures consolidated ecosystem telemetry inside the native core.
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native void configureTelemetry(
            boolean enabled,
            int intervalMinutes,
            String installationId,
            String gateVersion,
            String typeName,
            boolean shareServerName,
            String displayName,
            boolean regionEnabled,
            String regionCode,
            boolean shareServerAddress,
            String serverAddress);

    /**
     * Updates the current online player count sample for the next consolidated pulse.
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native void updateTelemetrySample(int onlinePlayers);

    /**
     * Records an internal status update for a satellite plugin ({@code CraftersStaff},
     * {@code CraftersBan}, {@code CraftersLogin}) without performing network I/O.
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native void reportPluginTelemetry(
            String plugin, boolean installed, boolean enabled, String version);

    /**
     * Pops the next anti-spam filtered telemetry notification as JSON, or {@code null} if empty.
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native String pollTelemetryNotice();

    /**
     * Returns the current consolidated telemetry state and last Worker response as JSON.
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native String getTelemetryStatus();

    /**
     * Immediately sends a validation pulse to the Server and returns the resulting status JSON.
     *
     * <p>Must be called from an asynchronous worker thread. Requires {@link #isLoaded()}.</p>
     */
    public static native String validateTelemetry();

    /**
     * Sends a fast best-effort {@code offline} signal when the server shuts down cleanly.
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native void shutdownTelemetry();

    /**
     * Evaluates one encoded envelope and returns the encoded decision.
     *
     * <p>Bytes in, bytes out: no Java object is constructed on the native side, so the wire
     * format can grow without touching the JNI surface. Returns {@code null} only when the JVM
     * cannot allocate the result, which callers must treat as a failure, not as an allow.</p>
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native byte[] process(byte[] envelope);

    /**
     * Merges a packaged default YAML into the file on disk, non-destructively.
     *
     * <p>Every key the file does not have yet is inserted with its comment block; every value and
     * comment already there is kept byte for byte. The previous file is copied to
     * {@code <path>.bak} before anything is replaced. A missing file is created from
     * {@code defaults}.</p>
     *
     * <p>Returns a one-line human readable summary - never throws and never returns {@code null} -
     * so a satellite can log the outcome and keep starting.</p>
     *
     * <p>Requires {@link #isLoaded()}.</p>
     */
    public static native String mergeYaml(String path, String defaults);
}
