package com.craftersstaff.plugin.utils;

import org.bukkit.ChatColor;
@SuppressWarnings("deprecation")


public class ColorUtils {

    public static String translate(String message) {
        if (message == null) return "";
        return com.craftersstaff.utils.MessageUtils.formatColors(message);
    }

    /**
     * Strips color codes from a string.
     */
    public static String stripColor(String message) {
        if (message == null) return "";
        return ChatColor.stripColor(message);
    }
}
