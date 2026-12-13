package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;
import java.util.UUID;

/**
 * Narrow internal Order execution boundary; no TAX_READ grant or profile-document access.
 * Both operations require the caller's local transaction on the same datasource, before domain locks.
 * This is coordination, NOT quote approval or legal readiness. No network calls while a guard is held.
 */
public interface TaxCheckoutExecution {
    /** Legacy only until the approved quote/catalog, taxPoint and invoice gates are implemented. */
    void requireLegacyCheckout(String merchantId, String storeId, TaxCheckoutReference reference);

    /** Validates backend ORDER_CREATE and Store scope, rechecks profile and holds the Merchant guard to commit. */
    TaxGuardSnapshot requireForLocalWrite(String merchantId, String storeId, Instant taxPointAt,
            String expectedProfileVersion, long expectedGuardRevision, UUID correlationId);
}
