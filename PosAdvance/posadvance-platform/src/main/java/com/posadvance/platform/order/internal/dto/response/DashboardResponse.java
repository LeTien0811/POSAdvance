package com.posadvance.platform.order.internal.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class DashboardResponse {
    private List<OrderResponse> recentOrders;
    private long pendingCount;
    private long failedCount;
    private BigDecimal maxTotalAmountInMonth;
}
