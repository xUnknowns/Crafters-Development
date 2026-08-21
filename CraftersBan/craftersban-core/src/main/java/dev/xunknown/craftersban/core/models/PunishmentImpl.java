package dev.xunknown.craftersban.core.models;

import dev.xunknown.craftersban.api.models.Punishment;
import dev.xunknown.craftersban.api.models.PunishmentType;

import java.util.UUID;

public class PunishmentImpl implements Punishment {
    
    private int id;
    private int typeId;
    private UUID uuid;
    private String name;
    private String ip;
    private PunishmentType type;
    private String reason;
    private UUID staffUuid;
    private String staffName;
    private String server;
    private long duration;
    private long start;
    private long end;
    private boolean active;
    private boolean silent;
    private UUID removedBy;
    private Long removedAt;

    public PunishmentImpl() {}

    @Override
    public int getId() { return id; }
    public void setId(int id) { this.id = id; }

    @Override
    public int getTypeId() { return typeId > 0 ? typeId : id; }
    public void setTypeId(int typeId) { this.typeId = typeId; }

    @Override
    public UUID getUuid() { return uuid; }
    public void setUuid(UUID uuid) { this.uuid = uuid; }

    @Override
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    @Override
    public String getIp() { return ip; }
    public void setIp(String ip) { this.ip = ip; }

    @Override
    public PunishmentType getType() { return type; }
    public void setType(PunishmentType type) { this.type = type; }

    @Override
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }

    @Override
    public UUID getStaffUuid() { return staffUuid; }
    public void setStaffUuid(UUID staffUuid) { this.staffUuid = staffUuid; }

    @Override
    public String getStaffName() { return staffName; }
    public void setStaffName(String staffName) { this.staffName = staffName; }

    @Override
    public String getServer() { return server; }
    public void setServer(String server) { this.server = server; }

    @Override
    public long getDuration() { return duration; }
    public void setDuration(long duration) { this.duration = duration; }

    @Override
    public long getStart() { return start; }
    public void setStart(long start) { this.start = start; }

    @Override
    public long getEnd() { return end; }
    public void setEnd(long end) { this.end = end; }

    @Override
    public boolean isActive() { return active && !isExpired(); }
    public void setActive(boolean active) { this.active = active; }

    @Override
    public boolean isSilent() { return silent; }
    public void setSilent(boolean silent) { this.silent = silent; }

    @Override
    public UUID getRemovedBy() { return removedBy; }
    public void setRemovedBy(UUID removedBy) { this.removedBy = removedBy; }

    @Override
    public Long getRemovedAt() { return removedAt; }
    public void setRemovedAt(Long removedAt) { this.removedAt = removedAt; }
    
    @Override
    public boolean isPermanent() {
        return duration == -1;
    }
    
    @Override
    public boolean isExpired() {
        if (isPermanent()) return false;
        return System.currentTimeMillis() > end;
    }
    
    @Override
    public long getRemainingTime() {
        if (isPermanent()) return -1;
        long remaining = end - System.currentTimeMillis();
        return remaining > 0 ? remaining : 0;
    }
}
