package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.common.security.SecurityUtils;
import com.posadvance.platform.order.internal.dto.response.DashboardResponse;
import com.posadvance.platform.order.internal.service.DashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController
@RequestMapping({ "/api/v1/orders/dashboard", "/api/v1/orders/dashboard/" })
@RequiredArgsConstructor
public class OrderDashboardController {

    private final DashboardService dashboardService;

    @GetMapping
    public ResponseEntity<DashboardResponse> getDashboard() {
        String merchantId = SecurityUtils.getCurrentMerchantId();
        log.info("Nhận yêu cầu lấy Dashboard từ merchant: {}", merchantId);

        DashboardResponse response = dashboardService.getDashboardData(merchantId);
        return ResponseEntity.ok(response);
    }
}
