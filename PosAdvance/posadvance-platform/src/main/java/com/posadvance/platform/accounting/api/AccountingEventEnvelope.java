package com.posadvance.platform.accounting.api;

import java.time.OffsetDateTime;

public record AccountingEventEnvelope(
        String eventId,
        String eventType,
        Integer eventVersion,
        String schemaVersion,
        String sourceService,
        String aggregateType,
        String aggregateId,
        Long aggregateVersion,
        OffsetDateTime occurredAt,
        String correlationId,
        String causationId,
        String merchantId,
        String storeId,
        String payload
) {
}

