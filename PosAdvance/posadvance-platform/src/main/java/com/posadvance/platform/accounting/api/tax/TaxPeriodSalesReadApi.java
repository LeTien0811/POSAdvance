package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;

/** Guard query under the same merchant tax configuration lock as cart checkout. */
public interface TaxPeriodSalesReadApi {
    boolean hasFinalizedSales(String merchant, Instant from, Instant toExclusive);
}
