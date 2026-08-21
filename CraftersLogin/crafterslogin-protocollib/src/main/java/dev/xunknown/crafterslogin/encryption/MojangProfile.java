package dev.xunknown.crafterslogin.encryption;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Represents the verified Mojang profile returned by sessionserver hasJoined.
 * Carries the real UUID, name, and skin/cape properties so that LoginPacketListener
 * can rewrite the LOGIN_SUCCESS GameProfile before it leaves the server.
 */
public class MojangProfile {

    /** Real Mojang UUID (with dashes). */
    public final UUID uuid;

    /** Exact case name as returned by Mojang (may differ from what the client typed). */
    public final String name;

    /**
     * Skin / cape properties. Each entry is: [name, value, signature].
     * "name" is always "textures" for the skin property.
     */
    public final List<String[]> properties;

    public MojangProfile(UUID uuid, String name, List<String[]> properties) {
        this.uuid    = uuid;
        this.name    = name;
        this.properties = properties != null ? properties : new ArrayList<>();
    }

    /**
     * Parses the JSON returned by Mojang's hasJoined endpoint without Gson.
     * Expected shape:
     * <pre>
     * {
     *   "id": "936fca8a875d4b46b2bcaaddd677703d",
     *   "name": "xUnknowns",
     *   "properties": [
     *     { "name": "textures", "value": "base64...", "signature": "sig..." }
     *   ]
     * }
     * </pre>
     *
     * @return a MojangProfile, or {@code null} if parsing fails.
     */
    public static MojangProfile parseFromJson(String json) {
        try {
            // ── UUID ────────────────────────────────────────────────────────────
            int idIdx = json.indexOf("\"id\":");
            if (idIdx == -1) return null;
            int idStart = json.indexOf('"', idIdx + 5) + 1;
            int idEnd   = json.indexOf('"', idStart);
            if (idStart <= 0 || idEnd <= idStart) return null;
            String rawId = json.substring(idStart, idEnd); // 32-char no-dash form
            UUID uuid = insertDashes(rawId);

            // ── Name ─────────────────────────────────────────────────────────────
            int nameIdx = json.indexOf("\"name\":");
            if (nameIdx == -1) return null;
            int nameStart = json.indexOf('"', nameIdx + 7) + 1;
            int nameEnd   = json.indexOf('"', nameStart);
            if (nameStart <= 0 || nameEnd <= nameStart) return null;
            String name = json.substring(nameStart, nameEnd);

            // ── Properties ───────────────────────────────────────────────────────
            List<String[]> properties = new ArrayList<>();
            int propsIdx = json.indexOf("\"properties\":");
            if (propsIdx != -1) {
                int arrStart = json.indexOf('[', propsIdx);
                int arrEnd   = json.lastIndexOf(']');
                if (arrStart != -1 && arrEnd > arrStart) {
                    String propsJson = json.substring(arrStart + 1, arrEnd);
                    // Split on property objects
                    int pos = 0;
                    while (pos < propsJson.length()) {
                        int objStart = propsJson.indexOf('{', pos);
                        if (objStart == -1) break;
                        int objEnd = propsJson.indexOf('}', objStart);
                        if (objEnd == -1) break;
                        String obj = propsJson.substring(objStart + 1, objEnd);
                        pos = objEnd + 1;

                        String propName  = extractJsonString(obj, "name");
                        String propValue = extractJsonString(obj, "value");
                        String propSig   = extractJsonString(obj, "signature"); // may be null

                        if (propName != null && propValue != null) {
                            properties.add(new String[]{propName, propValue, propSig});
                        }
                    }
                }
            }

            return new MojangProfile(uuid, name, properties);

        } catch (Exception e) {
            return null;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Private helpers
    // ─────────────────────────────────────────────────────────────────────────

    /** Convert a 32-char hex UUID string to a dashed UUID. */
    private static UUID insertDashes(String raw) {
        if (raw.length() != 32) throw new IllegalArgumentException("Bad UUID: " + raw);
        String dashed = raw.substring(0,  8) + "-"
                      + raw.substring(8,  12) + "-"
                      + raw.substring(12, 16) + "-"
                      + raw.substring(16, 20) + "-"
                      + raw.substring(20);
        return UUID.fromString(dashed);
    }

    /** Pull a string value from a simple flat JSON object snippet. */
    private static String extractJsonString(String obj, String key) {
        int kIdx = obj.indexOf("\"" + key + "\":");
        if (kIdx == -1) return null;
        int vStart = obj.indexOf('"', kIdx + key.length() + 3);
        if (vStart == -1) return null;
        vStart++; // skip opening quote
        // handle escaped quotes
        StringBuilder sb = new StringBuilder();
        while (vStart < obj.length()) {
            char c = obj.charAt(vStart++);
            if (c == '\\' && vStart < obj.length()) {
                sb.append(obj.charAt(vStart++));
            } else if (c == '"') {
                break;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
