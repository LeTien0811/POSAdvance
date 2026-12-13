package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;
import java.util.List;

/** Recorded-as-of reconstruction uses immutable events, not the mutable live projection. */
public record TaxTimelineResponse(String merchantId,long revision,Instant recordedAsOf,List<TaxTimelineEntry> entries) {
    public TaxTimelineResponse { entries=List.copyOf(entries); }
}
