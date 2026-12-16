package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.order.internal.dto.response.DashboardResponse;
import com.posadvance.platform.order.internal.service.DashboardService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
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

    @Autowired(required = false)
    private CurrentActorContextProvider actors;
    @Autowired(required = false)
    private AuthorizationApi authorizationApi;

    @GetMapping
    public ResponseEntity<DashboardResponse> getDashboard() {
        if (actors == null || authorizationApi == null) {
            throw new BusinessException("AUTHORIZATION_UNAVAILABLE", HttpStatus.FORBIDDEN);
        }
        var actor = actors.current();
        if (actor == null || actor.merchantId() == null || actor.merchantId().isBlank() || actor.membershipId() == null) {
            throw new BusinessException("Authenticated merchant membership is required", HttpStatus.UNAUTHORIZED);
        }
        String merchantId = actor.merchantId();
        boolean storeScoped = actor.storeId() != null && !actor.storeId().isBlank();
        var decision = authorizationApi.authorize(
                "ORDER_DIRECTORY",
                storeScoped ? "STORE" : "MERCHANT",
                storeScoped ? actor.storeId() : merchantId,
                merchantId,
                actor.storeId());
        if (decision == null || !decision.allowed()) {
            if (decision != null && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            throw new BusinessException("ORDER_DASHBOARD_ACCESS_DENIED", HttpStatus.FORBIDDEN);
        }
        log.info("Nhận yêu cầu lấy Dashboard từ merchant: {}, store: {}", merchantId, actor.storeId());
        DashboardResponse response = storeScoped && !actor.assignmentOwner()
                ? dashboardService.getStoreDashboardData(merchantId, actor.storeId())
                : dashboardService.getDashboardData(merchantId);
        return ResponseEntity.ok(response);
    }
}
