package com.craftersstaff.plugin.utils;

import com.craftersstaff.plugin.CraftersStaffPlugin;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;

/**
 * Detects whether CraftersStaff is running in STANDALONE mode or PROXY_BACKEND mode on Paper/Purpur 1.16+.
 */
public final class EnvironmentDetector {

    private static volatile boolean proxyDetected = false;
    private static volatile boolean detectionComplete = false;
    private static volatile EnvironmentType currentType = EnvironmentType.STANDALONE;

    private EnvironmentDetector() {
    }

    public static EnvironmentType detect() {
        return detect(null);
    }

    public static EnvironmentType detect(CraftersStaffPlugin plugin) {
        FileConfiguration loadedConfig = null;
        if (plugin != null && plugin.getConfigManager() != null) {
            try {
                loadedConfig = plugin.getConfigManager().getConfig("config");
            } catch (Exception ignored) {
            }
        }
        if (loadedConfig == null && plugin != null) {
            File configFile = new File(plugin.getDataFolder(), "config.yml");
            if (configFile.isFile()) {
                try {
                    loadedConfig = YamlConfiguration.loadConfiguration(configFile);
                } catch (Exception ignored) {
                }
            }
        }

        if (loadedConfig != null) {
            if (loadedConfig.getBoolean("network.force-standalone", false)) {
                setProxyDetected(false);
                return EnvironmentType.STANDALONE;
            }
            if (loadedConfig.getBoolean("network.proxy-mode", false)) {
                setProxyDetected(true);
                return EnvironmentType.PROXY_BACKEND;
            }
        }

        if (isPaperForwardingEnabled()) {
            setProxyDetected(true);
            return EnvironmentType.PROXY_BACKEND;
        }

        return detectionComplete && proxyDetected ? EnvironmentType.PROXY_BACKEND : EnvironmentType.STANDALONE;
    }

    private static boolean isPaperForwardingEnabled() {
        try {
            Class<?> globalConfigClass = Class.forName("io.papermc.paper.configuration.GlobalConfiguration");
            Object globalConfig = globalConfigClass.getMethod("get").invoke(null);
            Object proxies = globalConfig.getClass().getField("proxies").get(globalConfig);
            Object velocity = proxies.getClass().getField("velocity").get(proxies);
            if (velocity.getClass().getField("enabled").getBoolean(velocity)) {
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            File serverRoot = Bukkit.getWorldContainer().getAbsoluteFile().getParentFile();
            if (serverRoot == null) {
                serverRoot = new File(".");
            }
            File paperYml = new File(serverRoot, "paper.yml");
            if (paperYml.isFile()) {
                YamlConfiguration yml = YamlConfiguration.loadConfiguration(paperYml);
                if (yml.getBoolean("settings.velocity-support.enabled", false)) {
                    return true;
                }
            }
            File spigotYml = new File(serverRoot, "spigot.yml");
            if (spigotYml.isFile()) {
                YamlConfiguration yml = YamlConfiguration.loadConfiguration(spigotYml);
                if (yml.getBoolean("settings.bungeecord", false)) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    public static void setProxyDetected(boolean detected) {
        proxyDetected = detected;
        detectionComplete = true;
        currentType = detected ? EnvironmentType.PROXY_BACKEND : EnvironmentType.STANDALONE;
    }

    public static EnvironmentType getCurrentType() {
        return currentType;
    }

    public static boolean isProxyDetected() {
        return proxyDetected;
    }

    public static boolean shouldSendWebDirectly() {
        return !proxyDetected;
    }
}
