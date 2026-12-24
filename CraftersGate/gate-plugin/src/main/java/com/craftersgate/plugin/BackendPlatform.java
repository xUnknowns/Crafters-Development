package com.craftersgate.plugin;

import org.bukkit.Bukkit;

import java.util.Locale;

/**
 * Validates the backend runtime environment against the official Crafters ecosystem baseline
 * (Paper or Purpur on Minecraft 1.16 or newer).
 */
public final class BackendPlatform {

    private static final int MIN_MINOR_VERSION = 16;

    private final boolean supported;
    private final String platformName;
    private final String minecraftVersion;
    private final String rejectionReason;

    private BackendPlatform(
            boolean supported,
            String platformName,
            String minecraftVersion,
            String rejectionReason) {
        this.supported = supported;
        this.platformName = platformName;
        this.minecraftVersion = minecraftVersion;
        this.rejectionReason = rejectionReason;
    }

    public static BackendPlatform detect() {
        String rawName = Bukkit.getName() != null ? Bukkit.getName() : "Unknown";
        String mcVersion = extractMinecraftVersion(Bukkit.getBukkitVersion());
        int minor = parseMinorVersion(mcVersion);
        int major = parseMajorVersion(mcVersion);

        boolean versionSupported = major > 1 || (major == 1 && minor >= MIN_MINOR_VERSION);
        boolean isPurpur = hasClass("org.purpurmc.purpur.PurpurConfig")
                || rawName.toLowerCase(Locale.ROOT).contains("purpur");
        boolean hasPaper = isPurpur
                || hasClass("io.papermc.paper.configuration.GlobalConfiguration")
                || hasClass("io.papermc.paper.event.player.AsyncChatEvent")
                || hasClass("com.destroystokyo.paper.PaperConfig")
                || rawName.toLowerCase(Locale.ROOT).contains("paper");

        String detectedName = isPurpur ? "Purpur" : (hasPaper ? "Paper" : rawName);

        if (!hasPaper) {
            return new BackendPlatform(
                    false,
                    detectedName,
                    mcVersion,
                    "Unsupported server software '" + rawName + "'. CraftersGate requires Paper or Purpur 1.16+ "
                            + "(Spigot and CraftBukkit-only environments are no longer supported).");
        }

        if (!versionSupported) {
            return new BackendPlatform(
                    false,
                    detectedName,
                    mcVersion,
                    "Unsupported Minecraft version '" + mcVersion + "'. Minecraft 1.16 or newer is required.");
        }

        return new BackendPlatform(true, detectedName, mcVersion, null);
    }

    public boolean isSupported() {
        return supported;
    }

    public String platformName() {
        return platformName;
    }

    public String minecraftVersion() {
        return minecraftVersion;
    }

    public String rejectionReason() {
        return rejectionReason;
    }

    public String summary() {
        return platformName + " " + minecraftVersion;
    }

    private static boolean hasClass(String name) {
        try {
            Class.forName(name, false, BackendPlatform.class.getClassLoader());
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String extractMinecraftVersion(String bukkitVersion) {
        if (bukkitVersion == null || bukkitVersion.isBlank()) {
            return "unknown";
        }
        int dash = bukkitVersion.indexOf('-');
        return (dash > 0 ? bukkitVersion.substring(0, dash) : bukkitVersion).trim();
    }

    private static int parseMajorVersion(String version) {
        String[] parts = version.split("\\.");
        if (parts.length < 1) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[0].replaceAll("[^0-9]", ""));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static int parseMinorVersion(String version) {
        String[] parts = version.split("\\.");
        if (parts.length < 2) {
            return 0;
        }
        try {
            return Integer.parseInt(parts[1].replaceAll("[^0-9]", ""));
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }
}
