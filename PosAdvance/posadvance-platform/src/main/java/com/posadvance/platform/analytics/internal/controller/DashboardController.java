package com.posadvance.platform.analytics.internal.controller;

import com.posadvance.platform.analytics.internal.entity.DashboardView;
import com.posadvance.platform.analytics.internal.service.AnalyticsDashboardService;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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

    @GetMapping("/me")
    public ResponseEntity<?> getDashboard(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "User not authenticated"));
        }
        var actor=actors.current();
        if(actor==null || actor.merchantId()==null || actor.membershipId()==null) {
            throw new com.posadvance.platform.common.exception.BusinessException("Authenticated merchant membership is required",HttpStatus.UNAUTHORIZED);
        }
        String merchantId=actor.merchantId();

        log.info("Yêu cầu lấy DashboardView cho merchant: {}", merchantId);
        DashboardView view = dashboardService.getDashboardSafe(merchantId);
        return ResponseEntity.ok(view);
    }
}
