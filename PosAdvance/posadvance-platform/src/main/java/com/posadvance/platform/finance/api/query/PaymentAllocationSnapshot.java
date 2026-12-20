package com.posadvance.platform.finance.api.query;

import java.math.BigDecimal;

/** Finance-owned, read-only evidence of one persisted checkout payment
 * allocation. No Order entity or Order module type crosses this port;
 * the Order module fulfills it from its own allocation row. */
public record PaymentAllocationSnapshot(String allocationId, String orderId, String merchantId,
        String storeId, String paymentMethod, BigDecimal amount) {
}
