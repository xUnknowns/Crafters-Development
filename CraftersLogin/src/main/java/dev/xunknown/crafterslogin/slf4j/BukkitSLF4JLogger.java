package dev.xunknown.crafterslogin.slf4j;

import org.slf4j.Marker;
import org.slf4j.event.Level;
import org.slf4j.helpers.AbstractLogger;
import org.slf4j.helpers.MessageFormatter;

import java.util.logging.Logger;

/**
 * SLF4J Logger implementation that delegates to {@link java.util.logging.Logger}.
 * This ensures all internal library logs (Jedis, HikariCP, etc.) flow through
 * Bukkit's logging system instead of being printed to System.err.
 */
public class BukkitSLF4JLogger extends AbstractLogger {

    private static final long serialVersionUID = 1L;

    private final Logger julLogger;

    public BukkitSLF4JLogger(Logger julLogger) {
        this.name      = julLogger.getName();
        this.julLogger = julLogger;
    }

    // -----------------------------------------------------------------------
    // Level checks — map SLF4J levels to JUL levels
    // -----------------------------------------------------------------------

    @Override public boolean isTraceEnabled()              { return julLogger.isLoggable(java.util.logging.Level.FINEST); }
    @Override public boolean isTraceEnabled(Marker marker) { return isTraceEnabled(); }
    @Override public boolean isDebugEnabled()              { return julLogger.isLoggable(java.util.logging.Level.FINE); }
    @Override public boolean isDebugEnabled(Marker marker) { return isDebugEnabled(); }
    @Override public boolean isInfoEnabled()               { return julLogger.isLoggable(java.util.logging.Level.INFO); }
    @Override public boolean isInfoEnabled(Marker marker)  { return isInfoEnabled(); }
    @Override public boolean isWarnEnabled()               { return julLogger.isLoggable(java.util.logging.Level.WARNING); }
    @Override public boolean isWarnEnabled(Marker marker)  { return isWarnEnabled(); }
    @Override public boolean isErrorEnabled()              { return julLogger.isLoggable(java.util.logging.Level.SEVERE); }
    @Override public boolean isErrorEnabled(Marker marker) { return isErrorEnabled(); }

    // -----------------------------------------------------------------------
    // Core log dispatch
    // -----------------------------------------------------------------------

    @Override
    protected String getFullyQualifiedCallerName() {
        return null;
    }

    @Override
    protected void handleNormalizedLoggingCall(
            Level level, Marker marker, String messagePattern, Object[] arguments, Throwable throwable) {

        String message = MessageFormatter.basicArrayFormat(messagePattern, arguments);
        java.util.logging.Level julLevel = toJulLevel(level);

        if (throwable != null) {
            julLogger.log(julLevel, message, throwable);
        } else {
            julLogger.log(julLevel, message);
        }
    }

    private java.util.logging.Level toJulLevel(Level level) {
        return switch (level) {
            case TRACE -> java.util.logging.Level.FINEST;
            case DEBUG -> java.util.logging.Level.FINE;
            case INFO  -> java.util.logging.Level.INFO;
            case WARN  -> java.util.logging.Level.WARNING;
            case ERROR -> java.util.logging.Level.SEVERE;
        };
    }
}
