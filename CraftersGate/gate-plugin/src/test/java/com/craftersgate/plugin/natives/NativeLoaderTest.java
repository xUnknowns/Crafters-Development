package com.craftersgate.plugin.natives;

import com.craftersgate.api.GatePlatform;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Contract of the extraction step the plugin runs on every boot.
 *
 * <p>Deliberately does not map the library: {@link NativeBridgeTest} owns the JNI assertions,
 * and loading a second copy of the same binary in one JVM would only add noise.</p>
 */
@DisplayName("Native library extraction")
class NativeLoaderTest {

    private static final Logger LOGGER = Logger.getLogger("CraftersGateTest");

    @Test
    @DisplayName("the packaged binary is extracted under natives/<platform>/ inside the data folder")
    void extractsTheBundledBinary(@TempDir Path dataFolder) throws Exception {
        GatePlatform platform = GatePlatform.current();
        assertTrue(platform.isSupported(), "host is not packaged: " + platform);

        ClassLoader resources = getClass().getClassLoader();
        var packaged = resources.getResource(platform.resourcePath());
        assertNotNull(packaged, "missing from the build output: " + platform.resourcePath());

        Path extracted = NativeLoader.extract(dataFolder, platform, resources, LOGGER);

        assertTrue(Files.isRegularFile(extracted), "nothing extracted at " + extracted);
        assertEquals(platform.libraryFileName(), extracted.getFileName().toString());
        assertEquals(dataFolder.resolve("natives").resolve(platform.id()), extracted.getParent(),
                "binaries must never be written outside the plugin data folder");
        assertEquals(Files.size(Path.of(packaged.toURI())), Files.size(extracted),
                "extracted binary differs in size from the packaged one");
    }

    @Test
    @DisplayName("a warm start reuses the extracted file instead of rewriting it")
    void reusesTheExistingFile(@TempDir Path dataFolder) throws Exception {
        GatePlatform platform = GatePlatform.current();
        ClassLoader resources = getClass().getClassLoader();

        Path first = NativeLoader.extract(dataFolder, platform, resources, LOGGER);
        FileTime stamp = lastModified(first);
        Path second = NativeLoader.extract(dataFolder, platform, resources, LOGGER);

        assertEquals(first, second, "a warm start must resolve the same file");
        assertEquals(stamp, lastModified(second), "the file was rewritten on a warm start");
    }

    @Test
    @DisplayName("unsupported hosts fail with a clear message instead of a native crash")
    void rejectsUnsupportedPlatforms(@TempDir Path dataFolder) {
        IOException failure = assertThrows(IOException.class, () -> NativeLoader.extract(
                dataFolder, GatePlatform.UNSUPPORTED, getClass().getClassLoader(), LOGGER));

        assertTrue(failure.getMessage().contains("No native binary"), failure.getMessage());
    }

    private static FileTime lastModified(Path path) {
        try {
            return Files.getLastModifiedTime(path);
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }
}
