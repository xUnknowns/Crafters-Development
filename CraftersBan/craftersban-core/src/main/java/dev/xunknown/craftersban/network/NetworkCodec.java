package dev.xunknown.craftersban.network;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.nio.charset.StandardCharsets;

public final class NetworkCodec {
    public static final int MAX_PLUGIN_MESSAGE_BYTES = 30_000;
    public static final int MAX_TCP_MESSAGE_BYTES = 8 * 1024 * 1024;

    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

    public record DecodeOutcome(NetworkPayload payload, String errorReason) {
        public boolean isValid() {
            return payload != null && errorReason == null;
        }
    }

    private NetworkCodec() {
    }

    public static byte[] toBytes(NetworkPayload payload) {
        if (payload == null) {
            return new byte[0];
        }
        return GSON.toJson(payload).getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] toBytesChecked(NetworkPayload payload, int maxBytes) {
        byte[] encoded = toBytes(payload);
        if (encoded.length == 0) {
            throw new IllegalArgumentException("Encoded payload is empty.");
        }
        if (maxBytes > 0 && encoded.length > maxBytes) {
            throw new IllegalArgumentException(
                    "Payload size " + encoded.length + " bytes exceeds limit of " + maxBytes + " bytes.");
        }
        return encoded;
    }

    public static NetworkPayload fromBytes(byte[] bytes) {
        return decode(bytes, MAX_TCP_MESSAGE_BYTES).payload();
    }

    public static DecodeOutcome decode(byte[] bytes, int maxBytes) {
        if (bytes == null || bytes.length == 0) {
            return new DecodeOutcome(null, "Empty payload.");
        }
        if (maxBytes > 0 && bytes.length > maxBytes) {
            return new DecodeOutcome(
                    null,
                    "Payload size " + bytes.length + " bytes exceeds limit (" + maxBytes + " bytes).");
        }
        try {
            String json = new String(bytes, StandardCharsets.UTF_8);
            NetworkPayload payload = GSON.fromJson(json, NetworkPayload.class);
            if (payload == null || payload.getType() == null) {
                return new DecodeOutcome(null, "Malformed payload: missing required message type.");
            }
            return new DecodeOutcome(payload, null);
        } catch (JsonParseException | IllegalArgumentException ex) {
            return new DecodeOutcome(null, "Invalid JSON payload: " + ex.getClass().getSimpleName());
        }
    }
}
