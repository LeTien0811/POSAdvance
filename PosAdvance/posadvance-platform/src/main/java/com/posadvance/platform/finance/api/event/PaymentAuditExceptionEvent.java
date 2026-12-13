package com.posadvance.platform.finance.api.event;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Event fired when a payment audit exception is detected (e.g. Late Payment on a Terminal/Cancelled order).
 */
public record PaymentAuditExceptionEvent(
        String orderId,
        String storeId,
        BigDecimal amount,
        String exceptionType,
        String note,
        Instant occurredAt
) {
    public PaymentAuditExceptionEvent(String orderId, String storeId, BigDecimal amount, String exceptionType, String note) {
        this(orderId, storeId, amount, exceptionType, note, Instant.now());
    }
}

