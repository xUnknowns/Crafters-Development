package com.craftersgate.plugin;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Runtime console output for CraftersGate.
 *
 * <p>The startup block lives in {@link StartupLog}; everything printed after boot goes through
 * here so the whole console reads with one voice: the same prefix, a one-character severity mark
 * and a sentence instead of a fragment. The marks are ASCII because {@code java.util.logging}
 * never parses colour codes and several panels re-encode the log as latin-1.</p>
 *
 * <pre>
 *   [CraftersGate] Proxy link up: backend 'lobby' (3 satellites)
 *   [CraftersGate] [!] Channel craftersgate:bus is already registered
 *   [CraftersGate] [x] Could not map the native core
 *   [CraftersGate] [debug] Ignored bus frame type 9
 * </pre>
 */
public final class GateConsole {

    /** Fixed width prefix: a log full of these lines aligns on the message column. */
    public static final String PREFIX = "[CraftersGate] ";

    private GateConsole() {
    }

    public static void info(Logger log, String message) {
        log.info(PREFIX + message);
    }

    public static void warn(Logger log, String message) {
        log.warning(PREFIX + "[!] " + message);
    }

    public static void warn(Logger log, String message, Throwable failure) {
        log.log(Level.WARNING, PREFIX + "[!] " + message, failure);
    }

    public static void error(Logger log, String message) {
        log.severe(PREFIX + "[x] " + message);
    }

    public static void error(Logger log, String message, Throwable failure) {
        log.log(Level.SEVERE, PREFIX + "[x] " + message, failure);
    }

    /** FINE level: invisible unless the admin raises the logger, so no switch is needed. */
    public static void debug(Logger log, String message) {
        log.fine(PREFIX + "[debug] " + message);
    }
}