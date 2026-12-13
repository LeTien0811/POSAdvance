package com.posadvance.platform.analytics.api.dto;

import java.math.BigDecimal;

/**
 * Public DTO representing aggregated dashboard metrics.
 */
public record DashboardMetricsDto(
        String merchantId,
        BigDecimal totalRevenue,
        long totalOrders,
        long activeStores
) {
}
