package com.posadvance.platform.analytics.internal;

import com.posadvance.platform.analytics.api.AnalyticsApi;
import com.posadvance.platform.analytics.api.dto.DashboardMetricsDto;
import com.posadvance.platform.analytics.internal.entity.DashboardView;
import com.posadvance.platform.analytics.internal.service.AnalyticsDashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;

/**
 * Internal implementation of AnalyticsApi.
 * Encapsulated within analytics.internal package.
 */
@Service
@RequiredArgsConstructor
class AnalyticsServiceImpl implements AnalyticsApi {

    private final AnalyticsDashboardService dashboardService;

    @Override
    public DashboardMetricsDto getDashboardMetrics(String merchantId) {
        if (merchantId == null) {
            return new DashboardMetricsDto("N/A", BigDecimal.ZERO, 0, 0);
        }
        DashboardView view = dashboardService.getDashboardSafe(merchantId);
        return new DashboardMetricsDto(
                merchantId,
                view.getAvailableBalance() != null ? view.getAvailableBalance() : BigDecimal.ZERO,
                view.getTotalTransactions() != null ? view.getTotalTransactions() : 0L,
                1L
        );
    }
}
