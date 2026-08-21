package com.craftersstaff.plugin.utils;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

/**
 * Detector de entorno de ejecución
 * Detecta si el plugin está ejecutándose en modo standalone, con proxy, o como proxy
 */
public class EnvironmentDetector {

    private static boolean proxyDetected = false;
    private static boolean detectionComplete = false;
    private static EnvironmentType currentType = EnvironmentType.STANDALONE;

    /**
     * Detecta el entorno inicial basado en la configuración
     */
    public static EnvironmentType detect() {
        // Verificar si es un proxy por el nombre del servidor (raro en backend)
        String name = Bukkit.getServer().getName();
        String version = Bukkit.getServer().getVersion();
        String combined = (name + " " + version).toLowerCase();

        if (combined.contains("bungeecord") || combined.contains("waterfall") || combined.contains("velocity")) {
            return EnvironmentType.PROXY;
        }

        // Verificar configuración de proxy
        File configFile = new File("plugins/CraftersStaff/config.yml");
        if (configFile.exists()) {
            try {
                YamlConfiguration config = YamlConfiguration.loadConfiguration(configFile);
                boolean forceStandalone = config.getBoolean("network.force-standalone", false);
                boolean proxyMode = config.getBoolean("network.proxy-mode", false);

                if (forceStandalone) {
                    return EnvironmentType.STANDALONE;
                }

                if (proxyMode) {
                    return EnvironmentType.PROXY_BACKEND;
                }
            } catch (Exception ignored) {}
        }

        // Por defecto, asumir standalone hasta que se detecte proxy
        return detectionComplete && proxyDetected ? EnvironmentType.PROXY_BACKEND : EnvironmentType.STANDALONE;
    }

    /**
     * Marca que se ha detectado un proxy
     */
    public static void setProxyDetected(boolean detected) {
        proxyDetected = detected;
        detectionComplete = true;
        currentType = detected ? EnvironmentType.PROXY_BACKEND : EnvironmentType.STANDALONE;
    }

    /**
     * Obtiene el tipo de entorno actual
     */
    public static EnvironmentType getCurrentType() {
        return currentType;
    }

    /**
     * Verifica si se ha detectado un proxy
     */
    public static boolean isProxyDetected() {
        return proxyDetected;
    }

    /**
     * Determina el modo de operación web basado en el entorno
     * @return true si el backend debe enviar datos web directamente
     */
    public static boolean shouldSendWebDirectly() {
        // En standalone, el backend envía directamente
        // En proxy_backend, el proxy es quien coordina la información web
        return !proxyDetected;
    }
}

