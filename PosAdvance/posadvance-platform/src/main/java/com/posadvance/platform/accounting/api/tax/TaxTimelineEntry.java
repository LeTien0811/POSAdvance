package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

public record TaxTimelineEntry(String profileVersionId,Instant effectiveFrom,Instant effectiveTo,String decisionEventId) {
    public boolean contains(Instant at) { return !at.isBefore(effectiveFrom) && (effectiveTo==null || at.isBefore(effectiveTo)); }
}
