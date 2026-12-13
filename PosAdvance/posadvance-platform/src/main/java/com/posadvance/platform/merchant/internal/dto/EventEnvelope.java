package com.posadvance.platform.merchant.internal.dto;

import java.time.LocalDateTime;

public record EventEnvelope(
        String eventId,
        String eventType,
        Integer eventVersion,
        Integer schemaVersion,
        String sourceService,
        String aggregateType,
        String aggregateId,
        Long aggregateVersion,
        LocalDateTime occurredAt,
        String traceId,
        String payload
) {
}
