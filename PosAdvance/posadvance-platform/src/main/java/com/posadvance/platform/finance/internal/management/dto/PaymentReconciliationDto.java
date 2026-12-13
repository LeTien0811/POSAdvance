package com.posadvance.platform.finance.internal.management.dto;

import java.math.BigDecimal;
import java.sql.Timestamp;

/**
 * DTO representing an Order vs Payment reconciliation comparison record.
 */
public record PaymentReconciliationDto(
        String orderId,
        String orderCode,
        String storeId,
        String storeName,
        BigDecimal orderTotalAmount,
        String orderStatus,
        String paymentTransactionId,
        BigDecimal paymentAmount,
        String paymentStatus,
        String paymentMethod,
        Long payosOrderCode,
        BigDecimal difference,
        PaymentReconciliationStatus reconciliationStatus,
        String note,
        Timestamp occurredAt
) {
}

