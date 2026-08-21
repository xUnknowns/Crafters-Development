package com.craftersstaff.plugin.utils;

import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.Plugin;

public final class ConsoleUtil {
    private ConsoleUtil() {}

    public static void info(Plugin plugin, String message) {
        send(plugin, "&7" + message);
    }

    public static void warn(Plugin plugin, String message) {
        send(plugin, "&e⚠ " + message);
    }

    public static void error(Plugin plugin, String message) {
        send(plugin, "&c✖ " + message);
    }

    public static void debug(Plugin plugin, String message) {
        boolean debug = false;
        try {
            debug = plugin.getConfig().getBoolean("settings.debug", false);
        } catch (Exception ignored) {}
        if (debug) send(plugin, "&d[Debug]&7 " + message);
    }

    public static void info(String message) {
        send(resolvePlugin(), "&7" + message);
    }

    public static void warn(String message) {
        send(resolvePlugin(), "&e⚠ " + message);
    }

    public static void error(String message) {
        send(resolvePlugin(), "&c✖ " + message);
    }

    private static void send(Plugin plugin, String colored) {
        ConsoleCommandSender console = Bukkit.getConsoleSender();
        String prefix = "&8[&6CraftersStaff&8]";
        console.sendMessage(ColorUtils.translate(prefix + " " + colored));
    }

    private static Plugin resolvePlugin() {
        try {
            return Bukkit.getPluginManager().getPlugin("CraftersStaff");
        } catch (Exception ignored) {
            return null;
        }
    }
}
