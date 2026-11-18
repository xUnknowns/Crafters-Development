package com.craftersgate.plugin;

import java.util.function.Consumer;

/**
 * The startup console layout shared by every CraftersGate entry point.
 *
 * <p>One palette, one column width. This class deliberately references no server API: the same
 * JAR is loaded by Paper, BungeeCord and Velocity, which share no classes except the JDK. The
 * Bukkit entry point passes a console-sender sink through {@link #colored(Consumer)}, and the
 * proxy entry points pass their logger through {@link #plain(Consumer)}.</p>
 *
 * <p>Everything is plain ASCII on purpose - the previous banner used box-drawing characters and
 * arrived as {@code â–ˆâ–ˆ} on panels that decode the log as latin-1, which is most of them.</p>
 *
 * <p>The layout is a 68-column frame with a right-aligned value column so the block reads as a
 * table and the eye finds the three things that matter: platform, core and mode.</p>
 */
public final class StartupLog {

    /** 68 dashes: wide enough for a header, narrow enough for the usual web console. */
    private static final String RULE = "&8+" + "-".repeat(68) + "+";

    /** Wide enough for the longest label used here ("Environment"). */
    private static final int LABEL_WIDTH = 12;

    private final Consumer<String> sink;

    private StartupLog(Consumer<String> sink) {
        this.sink = sink;
    }

    /** Bukkit: a console-sender sink, which is the only one that turns {@code &} into colour. */
    public static StartupLog colored(Consumer<String> sink) {
        return new StartupLog(line -> sink.accept(toSection(line)));
    }

    /** Proxies: their loggers print {@code &6} verbatim, so the codes are removed instead. */
    public static StartupLog plain(Consumer<String> sink) {
        return new StartupLog(line -> sink.accept(strip(line)));
    }

    public void rule() {
        sink.accept(toSection(RULE));
    }

    /** Product name and version, the line that identifies the block in a busy log. */
    public void brand(String name, String version) {
        sink.accept(toSection("&8| &6&l" + name + " &e&lv" + version));
    }

    public void tagline(String text) {
        sink.accept(toSection("&8| &7" + text));
    }

    /** {@code Label       > value}, the only row shape used in the block. */
    public void field(String label, String value) {
        sink.accept(toSection("&8| &7" + pad(label) + "&8> &r" + value));
    }

    public void note(String text) {
        sink.accept(toSection("&8| &7" + text));
    }

    /** Closes the block with the number that tells an admin whether boot was healthy. */
    public void ready(String seconds) {
        field("Ready", "&a" + seconds);
        rule();
    }

    private static String pad(String label) {
        StringBuilder padded = new StringBuilder(label);
        while (padded.length() < LABEL_WIDTH) {
            padded.append(' ');
        }
        return padded.toString();
    }

    /** {@code &a} -> section sign, for the console sender. Unknown pairs are left untouched. */
    static String toSection(String line) {
        StringBuilder out = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (current == '&' && i + 1 < line.length() && isCode(line.charAt(i + 1))) {
                out.append('\u00a7').append(Character.toLowerCase(line.charAt(++i)));
            } else {
                out.append(current);
            }
        }
        return out.toString();
    }

    /** Removes {@code &x} pairs so a logger that does not parse them stays readable. */
    static String strip(String line) {
        StringBuilder out = new StringBuilder(line.length());
        for (int i = 0; i < line.length(); i++) {
            char current = line.charAt(i);
            if (current == '&' && i + 1 < line.length() && isCode(line.charAt(i + 1))) {
                i++;
            } else {
                out.append(current);
            }
        }
        return out.toString();
    }

    private static boolean isCode(char candidate) {
        return "0123456789abcdefklmnor".indexOf(Character.toLowerCase(candidate)) >= 0;
    }
}
