package com.posadvance.platform.finance.internal.management.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * Composite Overview DTO for Merchant or Store Financial Dashboard.
 */
public record FinanceOverviewDto(
        String merchantId,
        String storeId,
        String storeName,
        BigDecimal totalSuccessfulAmount,
        long totalSuccessfulCount,
        BigDecimal totalPendingAmount,
        long totalPendingCount,
        BigDecimal totalFailedAmount,
        long totalFailedCount,
        BigDecimal confirmedRefundAmount,
        Long confirmedRefundCount,
        List<StoreFinanceSummaryDto> storeBreakdowns,
        List<PaymentMethodBreakdownDto> paymentMethodBreakdowns,
        List<DailyRevenueDto> dailyRevenues
) {
    public record PaymentMethodBreakdownDto(
            String paymentMethod,
            String label,
            BigDecimal totalAmount,
            long transactionCount,
            double percentage
    ) {}

    public record DailyRevenueDto(
            String date,
            BigDecimal totalAmount,
            long transactionCount
    ) {}
}

