package com.posadvance.platform.IdentityProvisioning.dto;

import java.util.Objects;

import java.time.LocalDateTime;


public class EventEnvelope {
    private String eventId;
    private String sourceService;
    private String aggregateType;
    private String aggregateId;
    private Long aggregateVersion;
    private String eventType;
    private Integer eventVersion;
    private Integer schemaVersion;
    private LocalDateTime occurredAt;
    private String traceId;

    // Lưu ý: Payload ở đây nhận dưới dạng String thô (chứa chuỗi JSON của
    // RoleAssignmentRequested)
    private String payload;

    // Mã tường minh thay phần Lombok sinh tự động để biên dịch ổn định.
    public EventEnvelope() {}
    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }
    public String getSourceService() { return sourceService; }
    public void setSourceService(String sourceService) { this.sourceService = sourceService; }
    public String getAggregateType() { return aggregateType; }
    public void setAggregateType(String aggregateType) { this.aggregateType = aggregateType; }
    public String getAggregateId() { return aggregateId; }
    public void setAggregateId(String aggregateId) { this.aggregateId = aggregateId; }
    public Long getAggregateVersion() { return aggregateVersion; }
    public void setAggregateVersion(Long aggregateVersion) { this.aggregateVersion = aggregateVersion; }
    public String getEventType() { return eventType; }
    public void setEventType(String eventType) { this.eventType = eventType; }
    public Integer getEventVersion() { return eventVersion; }
    public void setEventVersion(Integer eventVersion) { this.eventVersion = eventVersion; }
    public Integer getSchemaVersion() { return schemaVersion; }
    public void setSchemaVersion(Integer schemaVersion) { this.schemaVersion = schemaVersion; }
    public LocalDateTime getOccurredAt() { return occurredAt; }
    public void setOccurredAt(LocalDateTime occurredAt) { this.occurredAt = occurredAt; }
    public String getTraceId() { return traceId; }
    public void setTraceId(String traceId) { this.traceId = traceId; }
    public String getPayload() { return payload; }
    public void setPayload(String payload) { this.payload = payload; }


    // equals/hashCode/toString tường minh thay phần @Data của Lombok sinh tự động.
    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        EventEnvelope other = (EventEnvelope) o;
        return Objects.equals(eventId, other.eventId) && Objects.equals(sourceService, other.sourceService) && Objects.equals(aggregateType, other.aggregateType) && Objects.equals(aggregateId, other.aggregateId) && Objects.equals(aggregateVersion, other.aggregateVersion) && Objects.equals(eventType, other.eventType) && Objects.equals(eventVersion, other.eventVersion) && Objects.equals(schemaVersion, other.schemaVersion) && Objects.equals(occurredAt, other.occurredAt) && Objects.equals(traceId, other.traceId) && Objects.equals(payload, other.payload);
    }

    @Override
    public int hashCode() {
        return Objects.hash(eventId, sourceService, aggregateType, aggregateId, aggregateVersion, eventType, eventVersion, schemaVersion, occurredAt, traceId, payload);
    }

    @Override
    public String toString() {
        return "EventEnvelope(" + "eventId=" + eventId + ", sourceService=" + sourceService + ", aggregateType=" + aggregateType + ", aggregateId=" + aggregateId + ", aggregateVersion=" + aggregateVersion + ", eventType=" + eventType + ", eventVersion=" + eventVersion + ", schemaVersion=" + schemaVersion + ", occurredAt=" + occurredAt + ", traceId=" + traceId + ", payload=" + payload + ")";
    }
}
