package com.craftersgate.plugin.natives;

import com.craftersgate.api.GatePlatform;
import com.craftersgate.api.GateVersions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * End-to-end verification of the JNI bridge.
 *
 * <p>Runs inside the Surefire JVM and loads the cdylib cargo produced moments earlier, so a
 * missing export, a wrong architecture, an unresolved runtime dependency or a protocol drift
 * fails here instead of on a production server.</p>
 *
 * <p>The library path arrives through {@code -Dgate.native.lib=...}, wired by
 * {@code gate-plugin/pom.xml}, so this works on Windows and Linux without changes.</p>
 */
@DisplayName("CraftersGate JNI bridge")
class NativeBridgeTest {

    private static Path library;

    @BeforeAll
    static void loadNativeLibrary() {
        String configured = System.getProperty("gate.native.lib", "").trim();
        assertFalse(configured.isEmpty(), "gate.native.lib is not set; run the build through Maven");

        library = Paths.get(configured).toAbsolutePath();
        assertTrue(Files.isRegularFile(library),
                "Native library was not built at " + library + " (run `cargo build --release`)");

        NativeGate.load(library);
        assertTrue(NativeGate.isLoaded(), "System.load returned without mapping the library");
    }

    @Test
    @DisplayName("ping() reaches Rust and comes back")
    void pingRoundTripsThroughRust() {
        String pong = NativeGate.ping();

        assertNotNull(pong, "Rust returned a null string");
        assertTrue(pong.startsWith(GateVersions.CORE_NAME), "Unexpected greeting: " + pong);
        assertTrue(pong.contains("protocol=" + GateVersions.PROTOCOL_VERSION), "Unexpected greeting: " + pong);

        System.out.println("[CraftersGate] Rust answered -> " + pong);
    }

    @Test
    @DisplayName("protocolVersion() matches the Java contract")
    void protocolVersionMatchesTheJavaContract() {
        assertEquals(GateVersions.PROTOCOL_VERSION, NativeGate.protocolVersion(),
                "The native binary and gate-api were not built from the same sources");
    }

    @Test
    @DisplayName("artifact name matches the platform declaration")
    void artifactNameMatchesThePlatformDeclaration() {
        String built = library.getFileName().toString();
        String declared = GatePlatform.current().libraryFileName();

        assertEquals(declared, built,
                "cargo produced " + built + " but GatePlatform expects " + declared);
    }
}
