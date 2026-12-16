package com.posadvance.platform.order.internal.cart;

import com.posadvance.platform.common.context.CurrentActorContext;
import com.posadvance.platform.common.context.MembershipDomain;
import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.common.spi.AuthorizationFenceApi;
import com.posadvance.platform.common.spi.MembershipAuthorityApi;
import com.posadvance.platform.common.spi.ScopedPermissionApi;
import com.posadvance.platform.finance.api.shift.OperationalShiftGate;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.util.List;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Xác minh CartAccess thực thi OperationalShiftGate.fence bên trong fence store.
 */
class CartAccessShiftGateTest {

    @AfterEach
    void cleanup() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @SuppressWarnings("unchecked")
    void storeInvokesOperationalShiftFence() {
        CurrentActorContext staff = new CurrentActorContext("STORE", "sub-1", "mem-1", "merch-1",
                "MERCHANT_STAFF", MembershipDomain.STORE, "store-1", null, null, 0L, null, null,
                "https://auth.test", "ACTIVE", "bind-1", 0L, "group-1", "work-1", "role-1");
        Jwt jwt = Jwt.withTokenValue("tok").header("alg", "none").subject("sub-1")
                .issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(300)).build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt, List.of()));

        MembershipAuthorityApi authority = mock(MembershipAuthorityApi.class);
        ScopedPermissionApi permissions = mock(ScopedPermissionApi.class);
        AuthorizationFenceApi fences = mock(AuthorizationFenceApi.class);
        OperationalShiftGate shiftGate = mock(OperationalShiftGate.class);

        when(authority.resolve(any())).thenReturn(new MembershipAuthorityApi.Resolved(staff));
        when(permissions.allowed(staff, "POS_OPERATION")).thenReturn(true);
        doAnswer(inv -> ((Supplier<?>) inv.getArgument(5)).get())
                .when(fences).within(eq("merch-1"), eq("store-1"), any(), any(), any(), any());
        doThrow(new BusinessException("OPERATIONAL_SHIFT_REQUIRED", HttpStatus.FORBIDDEN))
                .when(shiftGate).fence("merch-1", "store-1");

        CartAccess access = new CartAccess(() -> staff, authority, permissions, fences,
                mock(OrderCartRepository.class), mock(EntityManager.class));
        ReflectionTestUtils.setField(access, "operationalShifts", shiftGate);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> access.store("store-1", (a, s) -> "ok"));
        assertEquals("OPERATIONAL_SHIFT_REQUIRED", ex.getMessage());
        verify(shiftGate).fence("merch-1", "store-1");
    }
}
