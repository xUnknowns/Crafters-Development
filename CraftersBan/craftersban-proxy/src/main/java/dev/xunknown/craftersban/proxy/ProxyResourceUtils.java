package dev.xunknown.craftersban.proxy;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class ProxyResourceUtils {
    private ProxyResourceUtils() {
    }

    public static void copyIfMissing(ClassLoader classLoader, String resourceName, Path targetPath) throws IOException {
        if (Files.exists(targetPath)) {
            return;
        }

        Files.createDirectories(targetPath.getParent());
        try (InputStream inputStream = classLoader.getResourceAsStream(resourceName)) {
            if (inputStream == null) {
                throw new IOException("Missing bundled resource: " + resourceName);
            }
            Files.copy(inputStream, targetPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
