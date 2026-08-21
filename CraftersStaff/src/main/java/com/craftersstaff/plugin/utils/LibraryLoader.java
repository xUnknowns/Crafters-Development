package com.craftersstaff.plugin.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;

public class LibraryLoader {
    
    private static final String SQLITE_VERSION = "3.46.0.0";
    private static final String SQLITE_URL = "https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/" + SQLITE_VERSION + "/sqlite-jdbc-" + SQLITE_VERSION + ".jar";
    private static final String SQLITE_FILE = "sqlite-jdbc-" + SQLITE_VERSION + ".jar";

    public static void load(CraftersStaffPlugin plugin) {
        // Try to verify if class is already loaded (e.g. by Spigot 1.17+ libraries)
        try {
            Class.forName("org.sqlite.JDBC");
            return; 
        } catch (ClassNotFoundException e) {
            // Need to load manually
        }

        File libDir = new File(plugin.getDataFolder(), "lib");
        if (!libDir.exists()) libDir.mkdirs();

        File libFile = new File(libDir, SQLITE_FILE);
        
        if (!libFile.exists()) {
            com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "Downloading SQLite library (" + SQLITE_VERSION + ")...");
            try {
                URL url = URI.create(SQLITE_URL).toURL();
                try (InputStream in = url.openStream();
                     FileOutputStream out = new FileOutputStream(libFile)) {
                    byte[] buffer = new byte[4096];
                    int bytesRead;
                    while ((bytesRead = in.read(buffer)) != -1) {
                        out.write(buffer, 0, bytesRead);
                    }
                }
                com.craftersstaff.plugin.utils.ConsoleUtil.info(plugin, "SQLite library downloaded successfully.");
            } catch (Exception e) {
                com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Failed to download SQLite library. Please download it manually and place it in plugins/CraftersStaff/lib/");
                e.printStackTrace();
                return;
            }
        }

        // Inject into classpath
        try {
            ClassLoader classLoader = plugin.getClass().getClassLoader();
            
            // Handle URLClassLoader (Java 8-16, Spigot PluginClassLoader)
            if (classLoader instanceof URLClassLoader) {
                Method method = URLClassLoader.class.getDeclaredMethod("addURL", URL.class);
                method.setAccessible(true);
                method.invoke(classLoader, libFile.toURI().toURL());
            } else {
                // Fallback for newer Java versions / custom loaders if possible (unlikely to work easily without unsafe)
                // But Spigot PluginClassLoader is usually URLClassLoader.
                com.craftersstaff.plugin.utils.ConsoleUtil.warn(plugin, "Could not inject SQLite library: ClassLoader is not URLClassLoader.");
            }
        } catch (Exception e) {
            com.craftersstaff.plugin.utils.ConsoleUtil.error(plugin, "Failed to inject SQLite library: " + e.getMessage());
        }
    }
}
