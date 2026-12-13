package com.posadvance.platform.finance.api;
/** Internal coordination, not a detached summary. Same transaction, authoritative Order lock retained.
 * Only NEW offline CASH provenance is supported; records with pending/unknown/failed/online ambiguity fail closed.
 * This API never writes Payment state or invokes a provider.
 */
public interface ReservationPaymentSafetyApi {
    void requirePaidCash(String orderId,String merchantId,String storeId);
    /** Only CANCELLED + verified offline CASH + zero Payment rows. An active unpaid Order is not final release proof. */
    void requireUnpaidCashRelease(String orderId,String merchantId,String storeId);
}
