package dev.xunknown.crafterslogin.slf4j;

import org.slf4j.ILoggerFactory;
import org.slf4j.IMarkerFactory;
import org.slf4j.helpers.BasicMarkerFactory;
import org.slf4j.helpers.NOPMDCAdapter;
import org.slf4j.spi.MDCAdapter;
import org.slf4j.spi.SLF4JServiceProvider;

import java.util.logging.Logger;

/**
 * Custom SLF4J provider that routes all SLF4J log calls to Java's
 * {@link java.util.logging.Logger}, which Bukkit/Paper picks up cleanly
 * via its logging infrastructure.
 *
 * <p>This eliminates the "No SLF4J providers were found" warning that
 * Jedis and HikariCP print to System.err at startup, which in turn
 * triggers Bukkit's "Nag author" warning about System.out/err usage.
 *
 * <p>Registered via META-INF/services/org.slf4j.spi.SLF4JServiceProvider.
 */
public class BukkitSLF4JProvider implements SLF4JServiceProvider {

    public static final String REQUESTED_API_VERSION = "2.0.99";

    private ILoggerFactory loggerFactory;
    private IMarkerFactory markerFactory;
    private MDCAdapter mdcAdapter;

    @Override
    public ILoggerFactory getLoggerFactory() {
        return loggerFactory;
    }

    @Override
    public IMarkerFactory getMarkerFactory() {
        return markerFactory;
    }

    @Override
    public MDCAdapter getMDCAdapter() {
        return mdcAdapter;
    }

    @Override
    public String getRequestedApiVersion() {
        return REQUESTED_API_VERSION;
    }

    @Override
    public void initialize() {
        loggerFactory = name -> new BukkitSLF4JLogger(Logger.getLogger(name));
        markerFactory = new BasicMarkerFactory();
        mdcAdapter    = new NOPMDCAdapter();
    }
}
