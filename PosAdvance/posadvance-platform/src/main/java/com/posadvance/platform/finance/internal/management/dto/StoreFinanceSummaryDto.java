package com.posadvance.platform.finance.internal.management.dto;

import java.math.BigDecimal;

/**
 * Summary DTO of financial figures per store within a Merchant.
 */
public record StoreFinanceSummaryDto(
        String storeId,
        String storeName,
        BigDecimal totalRevenue,
        long successfulCount,
        BigDecimal pendingAmount,
        long pendingCount,
        BigDecimal failedAmount,
        long failedCount,
        String payosStatus,
        String bankAccountNumberMasked
) {
}

