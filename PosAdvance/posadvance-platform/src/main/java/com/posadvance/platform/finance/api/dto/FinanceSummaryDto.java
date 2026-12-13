package com.posadvance.platform.finance.api.dto;

import java.math.BigDecimal;

/**
 * Public DTO representing aggregate financial summary for a merchant or store.
 */
public record FinanceSummaryDto(
        String storeOrMerchantId,
        BigDecimal totalRevenue,
        long transactionCount
) {
}
