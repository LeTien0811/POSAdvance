package com.posadvance.platform.analytics.internal.controller;

import com.posadvance.platform.analytics.internal.entity.DashboardView;
import com.posadvance.platform.analytics.internal.service.AnalyticsDashboardService;
import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Slf4j
@RestController
@RequestMapping({"/api/v1/dashboard", "/api/v1/dashboard/"})
@RequiredArgsConstructor
public class DashboardController {

    private final AnalyticsDashboardService dashboardService;
    private final CurrentActorContextProvider actors;

    @Autowired(required = false)
    private AuthorizationApi authorizationApi;

    @GetMapping("/me")
    public ResponseEntity<?> getDashboard(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "User not authenticated"));
        }
        var actor=actors.current();
        if(actor==null || actor.merchantId()==null || actor.membershipId()==null) {
            throw new BusinessException("Authenticated merchant membership is required",HttpStatus.UNAUTHORIZED);
        }
        if (authorizationApi == null) {
            throw new BusinessException("AUTHORIZATION_UNAVAILABLE", HttpStatus.FORBIDDEN);
        }
        String merchantId = actor.merchantId();
        boolean storeScoped = actor.storeId() != null && !actor.storeId().isBlank();
        String action = storeScoped ? "STORE_OVERVIEW" : "MERCHANT_OVERVIEW";
        String resourceType = storeScoped ? "STORE" : "MERCHANT";
        String resourceId = storeScoped ? actor.storeId() : merchantId;
        var decision = authorizationApi.authorize(action, resourceType, resourceId, merchantId, actor.storeId());
        if (decision == null || !decision.allowed()) {
            if (decision != null && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())) {
                throw new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN);
            }
            throw new BusinessException("Dashboard access denied", HttpStatus.FORBIDDEN);
        }

        log.info("Yêu cầu lấy DashboardView cho merchant: {}", merchantId);
        DashboardView view = dashboardService.getDashboardSafe(merchantId);
        return ResponseEntity.ok(view);
    }
}
