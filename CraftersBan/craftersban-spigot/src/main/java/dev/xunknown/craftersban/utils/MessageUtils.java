package dev.xunknown.craftersban.utils;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

public class MessageUtils {

    public static String colorize(String message) {
        if (message == null) return "";
        return LegacyComponentSerializer.legacySection().serialize(
            LegacyComponentSerializer.legacyAmpersand().deserialize(message)
        );
    }

    public static String strip(String message) {
        if (message == null) return "";
        return PlainTextComponentSerializer.plainText().serialize(
            LegacyComponentSerializer.legacySection().deserialize(message.replace("&", "§"))
        );
    }
}
