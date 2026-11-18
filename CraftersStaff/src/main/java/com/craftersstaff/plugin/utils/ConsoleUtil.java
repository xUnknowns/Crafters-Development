package com.craftersstaff.plugin.utils;

import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.plugin.Plugin;

/**
 * Console output for CraftersStaff.
 *
 * <p>Two shapes, one palette. Runtime messages are single lines behind a {@code [CraftersStaff]}
 * prefix; the startup block is a 68-column ASCII frame printed without a prefix so it reads as one
 * table. The box-drawing characters of the previous banner were dropped on purpose: panels that
 * decode the log as latin-1 printed them as {@code â–ˆâ–ˆ}, and a startup block that looks broken is
 * worse than no block at all.</p>
 *
 * <p>Colour goes through {@link ColorUtils} on the console sender, which is the only sink that
 * turns {@code &} codes into colour. {@code java.util.logging} would print them verbatim.</p>
 */
public final class ConsoleUtil {

    private static final String PREFIX = "&8[&6CraftersStaff&8] ";

    /** 68 dashes: the same width as the CraftersGate frame, narrow enough for a web console. */
    private static final String RULE = "&8+" + "-".repeat(68) + "+";

    /** Wide enough for the longest label the startup block uses ("Environment"). */
    private static final int LABEL_WIDTH = 12;

    private ConsoleUtil() {}

    public static void info(Plugin plugin, String message) {
        raw(PREFIX + "&7" + message);
    }

    public static void warn(Plugin plugin, String message) {
        raw(PREFIX + "&e[!] " + message);
    }

    public static void error(Plugin plugin, String message) {
        raw(PREFIX + "&c[x] " + message);
    }

    public static void debug(Plugin plugin, String message) {
        boolean debug = false;
        try {
            debug = plugin.getConfig().getBoolean("settings.debug", false);
        } catch (Exception ignored) {
        }
        if (debug) raw(PREFIX + "&d[debug] &7" + message);
    }

    public static void info(String message) {
        info(resolvePlugin(), message);
    }

    public static void warn(String message) {
        warn(resolvePlugin(), message);
    }

    public static void error(String message) {
        error(resolvePlugin(), message);
    }

    /**
     * One startup phase: {@code [CraftersStaff] Core        > message}.
     *
     * <p>The label column is fixed so a restart reads as a checklist: every subsystem reports on
     * the same axis, success or failure.</p>
     */
    public static void phase(Plugin plugin, String label, String message) {
        raw(PREFIX + "&b" + pad(label) + "&8> &7" + message);
    }

    public static void rule(Plugin plugin) {
        raw(RULE);
    }

    /** Product line of the startup frame: name and version, the first thing an admin scans. */
    public static void brand(Plugin plugin, String name, String version) {
        raw("&8| &6&l" + name + " &e&lv" + version);
    }

    public static void tagline(Plugin plugin, String text) {
        raw("&8| &7" + text);
    }

    /** {@code Label       > value}: the only row shape used inside the frame. */
    public static void field(Plugin plugin, String label, String value) {
        raw("&8| &7" + pad(label) + "&8> &r" + value);
    }

    public static void note(Plugin plugin, String text) {
        raw("&8| &7" + text);
    }

    /** Closes the frame with the one number that tells an admin whether boot was healthy. */
    public static void ready(Plugin plugin, String value) {
        field(plugin, "Ready", "&a" + value);
        rule(plugin);
    }

    private static String pad(String label) {
        StringBuilder padded = new StringBuilder(label);
        while (padded.length() < LABEL_WIDTH) {
            padded.append(' ');
        }
        return padded.toString();
    }

    private static void raw(String colored) {
        ConsoleCommandSender console = Bukkit.getConsoleSender();
        console.sendMessage(ColorUtils.translate(colored));
    }

    /** The plugin instance for the overloads that are called without one. */
    private static Plugin resolvePlugin() {
        try {
            return Bukkit.getPluginManager().getPlugin("CraftersStaff");
        } catch (Exception ignored) {
            return null;
        }
    }
}
