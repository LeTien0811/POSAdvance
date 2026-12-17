package com.posadvance.platform.order.internal.controller;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.order.internal.service.DashboardService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class OrderDashboardScopeTest {
    private final DashboardService dashboards = mock(DashboardService.class);
    private final CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
    private final AuthorizationApi authorization = mock(AuthorizationApi.class);
    private final OrderDashboardController controller = new OrderDashboardController(dashboards);

    @BeforeEach void setUp() {
        ReflectionTestUtils.setField(controller, "actors", actors);
        ReflectionTestUtils.setField(controller, "authorizationApi", authorization);
    }

    private void actor(String scope, MembershipDomain domain, String store) {
        when(actors.current()).thenReturn(new CurrentActorContext(scope, "subject", "member", "m",
                domain.name() + "_STAFF", domain, store, null, null, null));
    }

    @Test void ownOrderPermissionCannotReadStoreDashboard() {
        actor("STORE", MembershipDomain.MERCHANT, "a");
        when(authorization.authorize("ORDER_READ_OWN", "STORE", "a", "m", "a"))
                .thenReturn(AuthorizationDecisionDto.permit("m", "member", "MERCHANT_STAFF"));
        assertThrows(BusinessException.class, controller::getDashboard);
        verifyNoInteractions(dashboards);
    }

    @Test void explicitStoreReadOnlyReturnsSelectedStore() {
        actor("STORE", MembershipDomain.STORE, "a");
        var allowed = AuthorizationDecisionDto.permit("m", "member", "STORE_STAFF");
        when(authorization.authorize("ORDER_READ_STORE", "STORE", "a", "m", "a")).thenReturn(allowed);
        when(authorization.checkStoreAccess("subject", "a")).thenReturn(allowed);
        controller.getDashboard();
        verify(dashboards).getStoreDashboardData("m", "a");
        verify(dashboards, never()).getDashboardData("m");
    }

    @Test void explicitMerchantReadReturnsMerchantDashboard() {
        actor("MERCHANT", MembershipDomain.MERCHANT, null);
        when(authorization.authorize("ORDER_READ", "MERCHANT", "m", "m", null))
                .thenReturn(AuthorizationDecisionDto.permit("m", "member", "MERCHANT_STAFF"));
        controller.getDashboard();
        verify(dashboards).getDashboardData("m");
    }

    @Test void wrongMembershipDecisionDoesNotPermitMerchantDashboard() {
        actor("MERCHANT", MembershipDomain.MERCHANT, null);
        when(authorization.authorize("ORDER_READ", "MERCHANT", "m", "m", null))
                .thenReturn(AuthorizationDecisionDto.permit("m", "other-member", "MERCHANT_STAFF"));
        assertThrows(BusinessException.class, controller::getDashboard);
        verifyNoInteractions(dashboards);
    }
}
