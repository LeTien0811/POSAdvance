package com.posadvance.platform.finance.internal.management.dto;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.UUID;

/**
 * Composite DTO representing a Payment Transaction with hydrated Store and Order context.
 */
public record PaymentTransactionDto(
        UUID id,
        String storeId,
        String storeName,
        String orderId,
        String orderCode,
        String orderStatus,
        BigDecimal orderTotalAmount,
        Long payosOrderCode,
        BigDecimal amount,
        BigDecimal refundAmount,
        BigDecimal netAmount,
        String paymentMethod,
        String status,
        PaymentReconciliationStatus reconciliationStatus,
        Timestamp createdAt,
        Timestamp paidAt
) {
}

