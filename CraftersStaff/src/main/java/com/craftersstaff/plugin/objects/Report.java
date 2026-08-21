package com.craftersstaff.plugin.objects;

import java.util.UUID;

public class Report {
    private final UUID id;
    private final long numericId;
    private final String reporterName;
    private final String reportedName;
    private final String category;
    private final String explanation;
    private final long timestamp;
    private ReportStatus status;
    private String staffInCharge;

    public Report(UUID id, long numericId, String reporterName, String reportedName, String category, String explanation, long timestamp, ReportStatus status, String staffInCharge) {
        this.id = id;
        this.numericId = numericId;
        this.reporterName = reporterName;
        this.reportedName = reportedName;
        this.category = category;
        this.explanation = explanation;
        this.timestamp = timestamp;
        this.status = status;
        this.staffInCharge = staffInCharge;
    }

    public UUID getId() {
        return id;
    }

    public long getNumericId() {
        return numericId;
    }

    public String getReporterName() {
        return reporterName;
    }

    public String getReportedName() {
        return reportedName;
    }

    public String getCategory() {
        return category;
    }

    public String getExplanation() {
        return explanation;
    }

    public long getTimestamp() {
        return timestamp;
    }

    public ReportStatus getStatus() {
        return status;
    }

    public void setStatus(ReportStatus status) {
        this.status = status;
    }

    public String getStaffInCharge() {
        return staffInCharge;
    }

    public void setStaffInCharge(String staffInCharge) {
        this.staffInCharge = staffInCharge;
    }

    public enum ReportStatus {
        PENDING,
        INVESTIGATING
    }
}
