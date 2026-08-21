package dev.xunknown.craftersban.api.models;

import java.util.UUID;

/**
 * Represents a punishment in the CraftersBan ecosystem.
 * Time values are strictly Epoch Milliseconds (UTC).
 */
public interface Punishment {
    
    int getId();
    int getTypeId();
    
    UUID getUuid();
    String getName();
    String getIp();
    
    PunishmentType getType();
    String getReason();
    
    UUID getStaffUuid();
    String getStaffName();
    String getServer();
    
    /**
     * @return Duration in milliseconds. -1 if permanent.
     */
    long getDuration();
    
    /**
     * @return The start time in epoch milliseconds.
     */
    long getStart();
    
    /**
     * @return The end time in epoch milliseconds.
     */
    long getEnd();
    
    boolean isActive();
    boolean isSilent();
    
    UUID getRemovedBy();
    Long getRemovedAt();

    boolean isPermanent();
    boolean isExpired();
    long getRemainingTime();
}
