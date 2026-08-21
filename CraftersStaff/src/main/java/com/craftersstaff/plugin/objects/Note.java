package com.craftersstaff.plugin.objects;

import java.util.UUID;

public class Note {
    private final UUID id;
    private long numericId;
    private final String targetName;
    private String staffName;
    private final String content;
    private final long timestamp;
    private NoteStatus status;
    private long completedAt;

    public Note(UUID id, long numericId, String targetName, String staffName, String content, long timestamp, NoteStatus status, long completedAt) {
        this.id = id;
        this.numericId = numericId;
        this.targetName = targetName;
        this.staffName = staffName;
        this.content = content;
        this.timestamp = timestamp;
        this.status = status;
        this.completedAt = completedAt;
    }

    public Note(UUID id, long numericId, String targetName, String staffName, String content, long timestamp) {
        this(id, numericId, targetName, staffName, content, timestamp, NoteStatus.PENDING, 0L);
    }

    public UUID getId() {
        return id;
    }

    public long getNumericId() {
        return numericId;
    }

    public String getTargetName() {
        return targetName;
    }

    public String getStaffName() {
        return staffName;
    }

    public void setStaffName(String staffName) {
        this.staffName = staffName;
    }

    public String getContent() {
        return content;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public NoteStatus getStatus() {
        return status;
    }

    public void setStatus(NoteStatus status) {
        this.status = status;
    }

    public long getCompletedAt() {
        return completedAt;
    }

    public void setCompletedAt(long completedAt) {
        this.completedAt = completedAt;
    }

    public enum NoteStatus {
        PENDING,
        IN_PROGRESS,
        COMPLETED
    }
}
