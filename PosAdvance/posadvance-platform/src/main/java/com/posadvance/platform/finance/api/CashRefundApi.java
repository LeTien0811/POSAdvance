package com.posadvance.platform.finance.api;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** CASH-only in-process port. Caller retains Order -> ReturnCase locks in the same transaction.
 * One full disbursement per ReturnCase. No provider, negative Payment or Order lifecycle writes. */
public interface CashRefundApi {
    record Command(UUID returnCaseId, String orderId, String merchantId, String storeId, BigDecimal amount) { }
    record Result(String outcome, UUID refundTransactionId, UUID shiftId, BigDecimal amount,
                  String currencyCode, String performedByMembershipId, Instant confirmedAt) { }
    Result disburse(Command command);
}
