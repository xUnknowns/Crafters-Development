package com.craftersgate.plugin.natives;

import com.craftersgate.api.GatePlatform;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.function.Consumer;
import java.util.logging.Logger;

/**
 * Extracts the bundled native library into the plugin data folder and hands back its path.
 *
 * <p>Why not {@code java.io.tmpdir}: shared game hostings routinely mount {@code /tmp} with
 * {@code noexec}, and Windows scanners flag freshly written DLLs in temp directories. The
 * library is therefore staged under {@code plugins/CraftersGate/natives/<platform>/}.</p>
 */
public final class NativeLoader {

    /** Sub folder of the plugin data directory that holds the extracted binaries. */
    private static final String NATIVES_FOLDER = "natives";

    private NativeLoader() {
        throw new AssertionError("No instances.");
    }

    /**
     * Extracts {@code natives/<platform>/<lib>} from the plugin JAR and returns the on-disk path.
     *
     * <p>If a binary of the same size is already present it is reused untouched. That matters
     * on Windows, where the file stays locked by the OS while it is mapped, so an in-place
     * overwrite during a reload would fail.</p>
     */
    public static Path extract(Path dataFolder, GatePlatform platform, ClassLoader resources, Logger logger)
            throws IOException {
        return extract(dataFolder, platform, resources, logger::fine, logger::warning);
    }

    /**
     * Same contract as {@link #extract(Path, GatePlatform, ClassLoader, Logger)}, with the two log
     * lines passed in instead of a {@code java.util.logging} logger. The proxy hosts log through
     * slf4j, and this class has no business knowing which framework is behind it.
     */
    public static Path extract(Path dataFolder, GatePlatform platform, ClassLoader resources,
                               Consumer<String> fine, Consumer<String> warning) throws IOException {

        if (!platform.isSupported()) {
            throw new IOException("No native binary is packaged for "
                    + System.getProperty("os.name") + " / " + System.getProperty("os.arch"));
        }

        String resourcePath = platform.resourcePath();
        byte[] payload = readResource(resources, resourcePath);

        Path directory = dataFolder.resolve(NATIVES_FOLDER).resolve(platform.id());
        Files.createDirectories(directory);

        Path target = directory.resolve(platform.libraryFileName());
        if (Files.isRegularFile(target) && Files.size(target) == payload.length) {
            fine.accept("Reusing native library " + target);
            return target;
        }

        return write(directory, target, payload, fine, warning);
    }

    private static byte[] readResource(ClassLoader resources, String resourcePath) throws IOException {
        try (InputStream stream = resources.getResourceAsStream(resourcePath)) {
            if (stream == null) {
                throw new IOException("Bundled native library not found in the plugin JAR: " + resourcePath
                        + " (run `cargo build --release` or use the packaged release JAR)");
            }
            return stream.readAllBytes();
        }
    }

    /**
     * Writes atomically through a temporary file so a partially written binary can never be
     * loaded. Falls back to a unique file name when the target is locked by a loaded library.
     */
    private static Path write(Path directory, Path target, byte[] payload,
                              Consumer<String> fine, Consumer<String> warning) throws IOException {
        Path temporary = directory.resolve(target.getFileName() + ".tmp");
        Files.write(temporary, payload,
                StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);

        try {
            try {
                Files.move(temporary, target,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException notAtomic) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            fine.accept("Extracted native library to " + target);
            return target;
        } catch (IOException locked) {
            // The previous JVM in this process (reload) still has the file mapped.
            Path fallback = directory.resolve(uniqueName(target));
            Files.move(temporary, fallback, StandardCopyOption.REPLACE_EXISTING);
            warning.accept("Native library " + target.getFileName() + " is locked; using "
                    + fallback.getFileName()
                    + ". A full server restart is required to reuse the original file name.");
            return fallback;
        }
    }

    /** {@code crafters_gate.dll} -> {@code crafters_gate-<epoch>.dll} */
    private static String uniqueName(Path target) {
        String name = target.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String suffix = "-" + System.currentTimeMillis();
        return dot < 0
                ? name + suffix
                : name.substring(0, dot) + suffix + name.substring(dot);
    }
}
