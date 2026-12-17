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
        // Dashboard includes other cashiers' orders and aggregate amounts.
        // Navigation/view permissions and own-order grants do not authorize it.
        var merchantDecision = !actor.nativeStore()
                && ("MERCHANT".equals(actor.membershipScope()) || "GROUP".equals(actor.membershipScope()))
                ? authorizationApi.authorize("ORDER_READ", "MERCHANT", merchantId, merchantId, null) : null;
        boolean merchantWide = allowed(merchantDecision, actor);
        if (!merchantWide) {
            if (!storeScoped) throw denied(merchantDecision);
            var storeDecision = authorizationApi.authorize("ORDER_READ_STORE", "STORE", actor.storeId(),
                    merchantId, actor.storeId());
            if (!allowed(storeDecision, actor)) throw denied(storeDecision);
        }
        if (storeScoped && !allowed(authorizationApi.checkStoreAccess(actor.subject(), actor.storeId()), actor)) {
            throw denied(null);
        }
        log.info("Nhận yêu cầu lấy Dashboard từ merchant: {}, store: {}", merchantId, actor.storeId());
        DashboardResponse response = merchantWide && (!storeScoped || actor.assignmentOwner())
                ? dashboardService.getDashboardData(merchantId)
                : dashboardService.getStoreDashboardData(merchantId, actor.storeId());
        return ResponseEntity.ok(response);
    }

    private static boolean allowed(com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision,
            com.posadvance.platform.common.context.CurrentActorContext actor) {
        return decision != null && decision.allowed() && actor.merchantId().equals(decision.merchantId())
                && actor.membershipId().equals(decision.membershipId());
    }

    private static BusinessException denied(com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto decision) {
        return new BusinessException(decision != null && "OPERATIONAL_SHIFT_REQUIRED".equals(decision.reason())
                ? "OPERATIONAL_SHIFT_REQUIRED" : "ORDER_DASHBOARD_ACCESS_DENIED", HttpStatus.FORBIDDEN);
    }
}
