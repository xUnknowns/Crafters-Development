package com.craftersstaff.plugin.utils;

import java.util.regex.Pattern;

public class ColorUtils {

    private static final Pattern STRIP_COLOR_PATTERN =
            Pattern.compile("(?i)(?:\\u00A7x(?:\\u00A7[0-9a-f]){6}|[\\u00A7&][0-9a-fk-or])");

    public static String translate(String message) {
        if (message == null) return "";
        return com.craftersstaff.utils.MessageUtils.formatColors(message);
    }

    /**
     * Strips color codes from a string without relying on deprecated Spigot APIs.
     */
    public static String stripColor(String message) {
        if (message == null) return "";
        return STRIP_COLOR_PATTERN.matcher(message).replaceAll("");
    }
}
