package com.posadvance.platform.IdentityProvisioning.dto;

import java.util.Objects;

import java.util.Date;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public class RoleAssignmentRequested {
    public static final int EVENT_VERSION = 1;

    @NotBlank(message = "event id is required")
    private String eventId;

    @NotBlank(message = "event type is required")
    private String eventType;

    @NotNull(message = "event version is required")
    private int eventVersion;

    private Date occurredAt;

    @NotBlank(message = "source is required")
    private String source;

    @NotBlank(message = "correlation id is required")
    private String correlationId;

    @NotNull(message = "data is required")
    private RoleAssignmentData data;

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public RoleAssignmentRequested() {}
    public RoleAssignmentRequested(String eventId, String eventType, int eventVersion, Date occurredAt, String source, String correlationId, RoleAssignmentData data) {
        this.eventId = eventId;
        this.eventType = eventType;
        this.eventVersion = eventVersion;
        this.occurredAt = occurredAt;
        this.source = source;
        this.correlationId = correlationId;
        this.data = data;
    }
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public int getEventVersion() { return eventVersion; }
    public void setEventVersion(int eventVersion) { this.eventVersion = eventVersion; }
    public Date getOccurredAt() { return occurredAt; }
    public void setOccurredAt(Date occurredAt) { this.occurredAt = occurredAt; }
    public String getSource() { return source; }
    public void setSource(String source) { this.source = source; }
    public String getCorrelationId() { return correlationId; }
    public void setCorrelationId(String correlationId) { this.correlationId = correlationId; }
    public RoleAssignmentData getData() { return data; }
    public void setData(RoleAssignmentData data) { this.data = data; }


    // equals/hashCode/toString tường minh thay phần @Data của Lombok sinh tự động.
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        RoleAssignmentRequested other = (RoleAssignmentRequested) o;
        return Objects.equals(eventId, other.eventId) && Objects.equals(eventType, other.eventType) && eventVersion == other.eventVersion && Objects.equals(occurredAt, other.occurredAt) && Objects.equals(source, other.source) && Objects.equals(correlationId, other.correlationId) && Objects.equals(data, other.data);
    }

    @Override
    public int hashCode() {
        return Objects.hash(eventId, eventType, eventVersion, occurredAt, source, correlationId, data);
    }

    @Override
    public String toString() {
        return "RoleAssignmentRequested(" + "eventId=" + eventId + ", eventType=" + eventType + ", eventVersion=" + eventVersion + ", occurredAt=" + occurredAt + ", source=" + source + ", correlationId=" + correlationId + ", data=" + data + ")";
    }
}
