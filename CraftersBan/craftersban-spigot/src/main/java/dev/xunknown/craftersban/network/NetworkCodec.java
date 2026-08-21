package dev.xunknown.craftersban.network;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.charset.StandardCharsets;

public final class NetworkCodec {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    private NetworkCodec() {
    }

    public static byte[] toBytes(NetworkPayload payload) {
        return GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
    }

    public static NetworkPayload fromBytes(byte[] bytes) {
        try {
            String json = new String(bytes, StandardCharsets.UTF_8);
            return GSON.fromJson(json, NetworkPayload.class);
        } catch (Exception ignored) {
            return null;
        }
    }
}
