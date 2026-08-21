package com.craftersstaff.plugin.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.ChatColor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
