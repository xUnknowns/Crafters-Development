package dev.xunknown.craftersban.network;

import com.google.gson.annotations.SerializedName;
import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;
import java.util.UUID;

public class NetworkPayload {
    public static final String CHANNEL = "craftersban:network";
    private static final String ZERO_UUID = "00000000-0000-0000-0000-000000000000";

    @SerializedName("type")
    private NetworkMessage type;

    @SerializedName("server")
    private String server;

    @SerializedName("punishment_id")
    private Integer punishmentId;

    @SerializedName("type_id")
    private Integer typeId;

    @SerializedName("player_uuid")
    private String playerUuid;

    @SerializedName("player_name")
    private String playerName;

    @SerializedName("player_ip")
    private String playerIp;

    @SerializedName("type_punishment")
    private String typePunishment;

    @SerializedName("reason")
    private String reason;

    @SerializedName("staff")
    private String staff;

    @SerializedName("staff_uuid")
    private String staffUuid;

    @SerializedName("duration")
    private Long duration;

    @SerializedName("start")
    private Long start;

    @SerializedName("end")
    private Long end;

    @SerializedName("active")
    private Boolean active;

    @SerializedName("silent")
    private Boolean silent;

    @SerializedName("broadcast_message")
    private String broadcastMessage;

    @SerializedName("kick_network_wide")
    private Boolean kickNetworkWide;

    @SerializedName("lockdown_enabled")
    private Boolean lockdownEnabled;

    @SerializedName("target_server")
    private String targetServer;

    public static NetworkPayload forPunishmentApplied(Punishment punishment, String broadcastMessage) {
        NetworkPayload payload = fromPunishment(punishment, NetworkMessage.PUNISHMENT_APPLIED);
        payload.setBroadcastMessage(broadcastMessage);
        payload.setKickNetworkWide(Boolean.TRUE);
        return payload;
    }

    public static NetworkPayload forPunishmentRemoved(
        Punishment punishment,
        String broadcastMessage,
        String removedByName,
        UUID removedByUuid
    ) {
        NetworkPayload payload = fromPunishment(punishment, NetworkMessage.PUNISHMENT_REMOVED);
        payload.setActive(Boolean.FALSE);
        payload.setBroadcastMessage(broadcastMessage);
        payload.setStaff(removedByName);
        payload.setStaffUuid(removedByUuid != null ? removedByUuid.toString() : ZERO_UUID);
        payload.setKickNetworkWide(Boolean.FALSE);
        return payload;
    }

    public static NetworkPayload forLockdownToggle(
        String originServer,
        boolean enabled,
        String reason,
        String staffName,
        UUID staffUuid,
        String broadcastMessage
    ) {
        NetworkPayload payload = new NetworkPayload();
        payload.setType(NetworkMessage.LOCKDOWN_TOGGLE);
        payload.setServer(originServer);
        payload.setReason(reason);
        payload.setStaff(staffName);
        payload.setStaffUuid(staffUuid != null ? staffUuid.toString() : ZERO_UUID);
        payload.setLockdownEnabled(enabled);
        payload.setBroadcastMessage(broadcastMessage);
        payload.setKickNetworkWide(Boolean.TRUE);
        return payload;
    }

    public static NetworkPayload fromPunishment(Punishment punishment, NetworkMessage messageType) {
        NetworkPayload payload = new NetworkPayload();
        payload.setType(messageType);
        payload.setServer(punishment.getServer());
        payload.setPunishmentId(punishment.getId());
        payload.setPlayerUuid(punishment.getUuid() != null ? punishment.getUuid().toString() : ZERO_UUID);
        payload.setPlayerName(punishment.getName());
        payload.setPlayerIp(punishment.getIp());
        payload.setTypePunishment(punishment.getType() != null ? punishment.getType().name() : null);
        payload.setReason(punishment.getReason());
        payload.setStaff(punishment.getStaffName());
        payload.setStaffUuid(punishment.getStaffUuid() != null ? punishment.getStaffUuid().toString() : ZERO_UUID);
        payload.setDuration(punishment.getDuration());
        payload.setStart(punishment.getStart());
        payload.setEnd(punishment.getEnd());
        payload.setActive(punishment.isActive());
        payload.setSilent(punishment.isSilent());
        payload.setTypeId(punishment.getTypeId());
        return payload;
    }

    public Punishment toPunishment() {
        if (typePunishment == null) {
            return null;
        }

        PunishmentType resolvedType;
        try {
            resolvedType = PunishmentType.valueOf(typePunishment);
        } catch (IllegalArgumentException invalidType) {
            return null;
        }

        dev.xunknown.craftersban.core.models.PunishmentImpl punishment = new dev.xunknown.craftersban.core.models.PunishmentImpl();
        punishment.setId(punishmentId != null ? punishmentId : 0);
        punishment.setTypeId(typeId != null ? typeId : 0);
        punishment.setUuid(parseUuid(playerUuid));
        punishment.setName(playerName);
        punishment.setIp(playerIp);
        punishment.setType(resolvedType);
        punishment.setReason(reason);
        punishment.setStaffName(staff);
        punishment.setStaffUuid(parseUuid(staffUuid));
        punishment.setServer(server);
        punishment.setDuration(duration != null ? duration : -1L);
        punishment.setStart(start != null ? start : System.currentTimeMillis());
        punishment.setEnd(end != null ? end : -1L);
        punishment.setActive(active == null || active);
        punishment.setSilent(silent != null && silent);
        return punishment;
    }

    private UUID parseUuid(String raw) {
        if (raw == null || raw.isBlank()) {
            return UUID.fromString(ZERO_UUID);
        }
        return UUID.fromString(raw);
    }

    public NetworkMessage getType() {
        return type;
    }

    public void setType(NetworkMessage type) {
        this.type = type;
    }

    public String getServer() {
        return server;
    }

    public void setServer(String server) {
        this.server = server;
    }

    public Integer getPunishmentId() {
        return punishmentId;
    }

    public void setPunishmentId(Integer punishmentId) {
        this.punishmentId = punishmentId;
    }

    public Integer getTypeId() {
        return typeId;
    }

    public void setTypeId(Integer typeId) {
        this.typeId = typeId;
    }

    public String getPlayerUuid() {
        return playerUuid;
    }

    public void setPlayerUuid(String playerUuid) {
        this.playerUuid = playerUuid;
    }

    public String getPlayerName() {
        return playerName;
    }

    public void setPlayerName(String playerName) {
        this.playerName = playerName;
    }

    public String getPlayerIp() {
        return playerIp;
    }

    public void setPlayerIp(String playerIp) {
        this.playerIp = playerIp;
    }

    public String getTypePunishment() {
        return typePunishment;
    }

    public void setTypePunishment(String typePunishment) {
        this.typePunishment = typePunishment;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getStaff() {
        return staff;
    }

    public void setStaff(String staff) {
        this.staff = staff;
    }

    public String getStaffUuid() {
        return staffUuid;
    }

    public void setStaffUuid(String staffUuid) {
        this.staffUuid = staffUuid;
    }

    public Long getDuration() {
        return duration;
    }

    public void setDuration(Long duration) {
        this.duration = duration;
    }

    public Long getStart() {
        return start;
    }

    public void setStart(Long start) {
        this.start = start;
    }

    public Long getEnd() {
        return end;
    }

    public void setEnd(Long end) {
        this.end = end;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }

    public Boolean getSilent() {
        return silent;
    }

    public void setSilent(Boolean silent) {
        this.silent = silent;
    }

    public String getBroadcastMessage() {
        return broadcastMessage;
    }

    public void setBroadcastMessage(String broadcastMessage) {
        this.broadcastMessage = broadcastMessage;
    }

    public Boolean getKickNetworkWide() {
        return kickNetworkWide;
    }

    public void setKickNetworkWide(Boolean kickNetworkWide) {
        this.kickNetworkWide = kickNetworkWide;
    }

    public Boolean getLockdownEnabled() {
        return lockdownEnabled;
    }

    public void setLockdownEnabled(Boolean lockdownEnabled) {
        this.lockdownEnabled = lockdownEnabled;
    }

    public String getTargetServer() {
        return targetServer;
    }

    public void setTargetServer(String targetServer) {
        this.targetServer = targetServer;
    }
}
