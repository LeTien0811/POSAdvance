package com.posadvance.platform.analytics.api;

import com.posadvance.platform.analytics.api.dto.DashboardMetricsDto;

/**
 * Public Contract for Analytics & Dashboard Read Model queries.
 */
public interface AnalyticsApi {

    /**
     * Get real-time aggregated dashboard metrics for a merchant.
     */
    DashboardMetricsDto getDashboardMetrics(String merchantId);
}
