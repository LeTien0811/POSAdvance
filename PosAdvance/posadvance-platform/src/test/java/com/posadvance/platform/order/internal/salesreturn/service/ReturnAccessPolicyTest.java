package com.posadvance.platform.order.internal.salesreturn.service;

import com.posadvance.platform.authorization.api.AuthorizationApi;
import com.posadvance.platform.authorization.api.dto.authorization.AuthorizationDecisionDto;
import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.CurrentActorContextProvider;
import com.posadvance.platform.common.security.SecurityUtils;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class ReturnAccessPolicyTest {
    @Test
    void returnRequestUsesCanonicalSeededPermission() {
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        CurrentActorContext actor = mock(CurrentActorContext.class);
        when(actors.current()).thenReturn(actor);
        when(actor.keycloakUserId()).thenReturn("owner-1");
        when(actor.membershipId()).thenReturn("membership-1");
        when(actor.merchantId()).thenReturn("merchant-1");
        when(actor.membershipScope()).thenReturn("MERCHANT");
        AuthorizationDecisionDto allowed = mock(AuthorizationDecisionDto.class);
        when(allowed.allowed()).thenReturn(true);
        when(allowed.merchantId()).thenReturn("merchant-1");
        when(allowed.membershipId()).thenReturn("membership-1");
        when(authorization.checkStoreAccess("owner-1", "store-1")).thenReturn(allowed);
        when(authorization.authorize("SALES_RETURN_REQUEST_CREATE", "SALES_RETURN",
                "order-1", "merchant-1", "store-1")).thenReturn(allowed);

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentKeycloakUserId).thenReturn("owner-1");
            var result = new ReturnAccessPolicy(actors, authorization)
                    .require("merchant-1", "store-1", "order-1", "SALES_RETURN_REQUEST_CREATE");
            assertEquals(actor, result);
        }
        verify(authorization).authorize("SALES_RETURN_REQUEST_CREATE", "SALES_RETURN",
                "order-1", "merchant-1", "store-1");
        verify(authorization, never()).authorize(eq("ORDER_RETURN_REQUEST"), anyString(),
                anyString(), anyString(), anyString());
    }

    @Test
    void refundApprovalUsesCanonicalSeededPermission() {
        assertCanonical("SALES_RETURN_REFUND_APPROVE", "SALES_RETURN", "REFUND_APPROVAL");
    }

    @Test
    void refundExecutionUsesCanonicalSeededPermission() {
        assertCanonical("SALES_REFUND_EXECUTE", "SALES_REFUND", "REFUND_DISBURSEMENT");
    }

    private void assertCanonical(String action, String resourceType, String legacyAction) {
        CurrentActorContextProvider actors = mock(CurrentActorContextProvider.class);
        AuthorizationApi authorization = mock(AuthorizationApi.class);
        CurrentActorContext actor = mock(CurrentActorContext.class);
        when(actors.current()).thenReturn(actor);
        when(actor.keycloakUserId()).thenReturn("owner-1");
        when(actor.membershipId()).thenReturn("membership-1");
        when(actor.merchantId()).thenReturn("merchant-1");
        when(actor.membershipScope()).thenReturn("MERCHANT");
        AuthorizationDecisionDto allowed = mock(AuthorizationDecisionDto.class);
        when(allowed.allowed()).thenReturn(true);
        when(allowed.merchantId()).thenReturn("merchant-1");
        when(allowed.membershipId()).thenReturn("membership-1");
        when(authorization.checkStoreAccess("owner-1", "store-1")).thenReturn(allowed);
        when(authorization.authorize(action, resourceType,
                "case-1", "merchant-1", "store-1")).thenReturn(allowed);

        try (MockedStatic<SecurityUtils> security = mockStatic(SecurityUtils.class)) {
            security.when(SecurityUtils::getCurrentKeycloakUserId).thenReturn("owner-1");
            var result = new ReturnAccessPolicy(actors, authorization)
                    .require("merchant-1", "store-1", "case-1", action);
            assertEquals(actor, result);
        }
        verify(authorization).authorize(action, resourceType,
                "case-1", "merchant-1", "store-1");
        verify(authorization, never()).authorize(eq(legacyAction), anyString(),
                anyString(), anyString(), anyString());
    }
}
