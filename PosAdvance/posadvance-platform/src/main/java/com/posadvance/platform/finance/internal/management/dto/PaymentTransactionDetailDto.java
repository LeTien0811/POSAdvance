package com.posadvance.platform.finance.internal.management.dto;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.util.UUID;

/**
 * Detailed Composite DTO for a specific Payment Transaction.
 */
public record PaymentTransactionDetailDto(
        UUID id,
        String merchantId,
        String storeId,
        String storeName,
        String storeAddress,
        String orderId,
        String orderCode,
        String orderStatus,
        BigDecimal orderTotalAmount,
        Timestamp orderCreatedAt,
        Long payosOrderCode,
        BigDecimal amount,
        BigDecimal refundAmount,
        BigDecimal netAmount,
        String paymentMethod,
        String status,
        PaymentReconciliationStatus reconciliationStatus,
        String reconciliationNote,
        String bankCode,
        String bankAccountNumberMasked,
        String bankAccountName,
        Timestamp createdAt,
        Timestamp paidAt
) {
}

