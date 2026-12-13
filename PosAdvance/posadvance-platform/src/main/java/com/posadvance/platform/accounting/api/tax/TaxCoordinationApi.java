package com.posadvance.platform.accounting.api.tax;

import java.time.Instant;
import java.util.UUID;

/**
 * Future Order boundary. Requires an existing local DB transaction on the same datasource.
 * Locks last until caller commit/rollback; a deferred DB assertion rejects stale/boundary/deadline violations.
 * No provider/network calls while held. No automatic retries here; caller owns durable Order idempotency.
 * Acquire this guard before domain write locks. Caller must separately validate quote, approved rules and taxPoint provenance.
 * Live Checkout does NOT call this API yet.
 */
public interface TaxCoordinationApi {
    TaxGuardSnapshot requireForLocalWrite(String storeId,Instant taxPointAt,String expectedProfileVersion,
            long expectedGuardRevision,UUID correlationId);
}
