package dev.xunknown.crafterslogin.utils;

import java.io.UnsupportedEncodingException;
import java.util.UUID;

public class UUIDUtils {

    public static UUID generateOfflineUUID(String name) {
        try {
            return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name.toLowerCase()).getBytes("UTF-8"));
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException("UTF-8 encoding not supported", e);
        }
    }

    public static boolean isVersion4(UUID uuid) {
        return uuid.version() == 4;
    }

    public static boolean isVersion3(UUID uuid) {
        return uuid.version() == 3;
    }

    public static UUID fromString(String uuid) {
        if (uuid == null || uuid.isEmpty()) return null;
        try {
            return UUID.fromString(uuid);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static boolean isOfflineUUID(UUID uuid, String playerName) {
        UUID expectedOffline = generateOfflineUUID(playerName);
        return uuid.equals(expectedOffline);
    }
}
