package dev.xunknown.craftersban.discord;

import com.google.gson.Gson;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import dev.xunknown.craftersban.core.models.PunishmentImpl;

import java.util.UUID;

/**
 * Action produced by CraftersGate's asynchronous Discord Bot when a sanction or revocation is
 * executed from Discord, allowing Java backends or proxies to kick online players and broadcast.
 */
public final class DiscordBotAction {

    private static final Gson GSON = new Gson();
    private static final UUID ZERO_UUID = UUID.fromString("00000000-0000-0000-0000-000000000000");

    public String action;
    public int id;
    public int typeId;
    public String punishmentType;
    public String uuid;
    public String name;
    public String ip;
    public String reason;
    public String staffName;
    public String server;
    public long duration;
    public long start;
    public long end;

    public static DiscordBotAction fromJson(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return GSON.fromJson(json, DiscordBotAction.class);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    public Punishment toPunishment() {
        PunishmentImpl p = new PunishmentImpl();
        p.setId(id);
        p.setTypeId(typeId);
        PunishmentType parsedType = PunishmentType.BAN;
        if (punishmentType != null && !punishmentType.isBlank()) {
            try {
                parsedType = PunishmentType.valueOf(punishmentType);
            } catch (IllegalArgumentException ignored) {
            }
        }
        p.setType(parsedType);
        p.setUuid(safeUuid(uuid));
        p.setName(name);
        p.setIp(ip != null && !ip.isBlank() ? ip : null);
        p.setReason(reason);
        p.setStaffUuid(ZERO_UUID);
        p.setStaffName(staffName != null ? staffName : "Discord");
        p.setServer(server != null ? server : "Discord");
        p.setDuration(duration);
        p.setStart(start);
        p.setEnd(end);
        p.setActive("ban".equalsIgnoreCase(action));
        p.setSilent(false);
        return p;
    }

    private static UUID safeUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(raw.trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
