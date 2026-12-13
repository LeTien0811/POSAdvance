package com.posadvance.platform.merchant.api.dto;

import java.time.LocalDateTime;

public record CreateOutboxEventCommand(
        String eventId,
        String eventType,
        int eventVersion,
        int schemaVersion,
        String sourceService,
        String aggregateType,
        String aggregateId,
        Long aggregateVersion,
        String topic,
        String eventKey,
        LocalDateTime occurredAt,
        String traceId,
        Object payload) {
    public String getEventId() {
        return eventId;
    }

    public String getEventType() {
        return eventType;
    }

    public int getEventVersion() {
        return eventVersion;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public String getSourceService() {
        return sourceService;
    }

    public String getAggregateType() {
        return aggregateType;
    }

    public String getAggregateId() {
        return aggregateId;
    }

    public Long getAggregateVersion() {
        return aggregateVersion;
    }

    public String getTopic() {
        return topic;
    }

    public String getEventKey() {
        return eventKey;
    }

    public LocalDateTime getOccurredAt() {
        return occurredAt;
    }

    public String getTraceId() {
        return traceId;
    }

    public Object getPayload() {
        return payload;
    }
}
