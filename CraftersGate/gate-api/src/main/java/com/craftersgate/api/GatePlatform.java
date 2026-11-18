package com.craftersgate.api;

import java.util.Locale;

/**
 * Supported operating system / architecture pairs and the native library that ships for each.
 *
 * <p>The resource path layout is a hard contract with the build: the {@code natives} directory
 * is populated by Maven for the host platform and by CI for every supported platform.</p>
 */
public enum GatePlatform {

    WINDOWS_X86_64("windows-x86_64", "crafters_gate.dll"),
    LINUX_X86_64("linux-x86_64", "libcrafters_gate.so"),

    /** Detected host is not packaged. Reported as a clean error instead of a crash. */
    UNSUPPORTED("unsupported", "");

    private final String id;
    private final String libraryFileName;

    GatePlatform(String id, String libraryFileName) {
        this.id = id;
        this.libraryFileName = libraryFileName;
    }

    /** Directory name under {@code natives/}, also used as the on-disk folder name. */
    public String id() {
        return id;
    }

    /** Name of the shared library produced by cargo for this platform. */
    public String libraryFileName() {
        return libraryFileName;
    }

    /** Classpath location of the bundled binary, e.g. {@code natives/linux-x86_64/libcrafters_gate.so}. */
    public String resourcePath() {
        return "natives/" + id + "/" + libraryFileName;
    }

    public boolean isSupported() {
        return this != UNSUPPORTED;
    }

    /**
     * Resolves the current JVM host.
     *
     * <p>Only x86_64 with a packaged binary is considered supported. Adding a target means
     * adding one enum entry plus one job in the GitHub Actions matrix.</p>
     */
    public static GatePlatform current() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        String arch = System.getProperty("os.arch", "").toLowerCase(Locale.ROOT);

        boolean x86_64 = arch.equals("amd64") || arch.equals("x86_64") || arch.equals("x64");
        if (!x86_64) {
            return UNSUPPORTED;
        }
        if (os.contains("win")) {
            return WINDOWS_X86_64;
        }
        if (os.contains("linux") || os.contains("nux")) {
            return LINUX_X86_64;
        }
        return UNSUPPORTED;
    }
}
