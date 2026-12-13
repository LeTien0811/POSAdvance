package com.posadvance.platform.finance.api.event;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Public Spring Application Event published when payment is successfully confirmed.
 * Consumed asynchronously/in-process by Order module to transition status to PAID.
 */
public record PaymentCompletedEvent(
        String orderId,
        String merchantId,
        String storeId,
        BigDecimal amount,
        String paymentMethod,
        Instant completedAt
) {
}
