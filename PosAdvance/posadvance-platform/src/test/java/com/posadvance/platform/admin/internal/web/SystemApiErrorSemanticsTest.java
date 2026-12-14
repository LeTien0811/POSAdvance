package com.posadvance.platform.admin.internal.web;

import com.posadvance.platform.admin.api.AdminContracts;
import com.posadvance.platform.admin.api.AdminPorts;
import com.posadvance.platform.admin.api.SystemMembershipQueryApi;
import com.posadvance.platform.admin.internal.application.ActorIdentity;
import com.posadvance.platform.admin.internal.application.AdminContextService;
import com.posadvance.platform.admin.internal.application.SystemAccessGuard;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.MissingRequestHeaderException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Kiểm thử chuẩn hóa HTTP status semantics cho System Admin APIs (GRADUATION-09B P1):
 * - 401 khi chưa xác thực.
 * - 403 khi thiếu header ngữ cảnh System (X-Admin-Scope / X-System-Membership-Id) hoặc Business User gọi /available-contexts.
 * - 400 cho header thiếu khác (không ép mọi lỗi thành 403).
 * - 200 cho System Actor hợp lệ dù MerchantPort stub đang 503.
 */
class SystemApiErrorSemanticsTest {

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void mapsMissingSystemHeadersTo403AndOtherMissingHeadersTo400() throws Exception {
        var handler = new AdminErrorHandler();
        var param = mock(MethodParameter.class);

        var scopeResp = handler.missingHeader(new MissingRequestHeaderException("X-Admin-Scope", param));
        assertEquals(403, scopeResp.getStatusCode().value());

        var membershipResp = handler.missingHeader(new MissingRequestHeaderException("X-System-Membership-Id", param));
        assertEquals(403, membershipResp.getStatusCode().value());

        var otherResp = handler.missingHeader(new MissingRequestHeaderException("X-Idempotency-Key", param));
        assertEquals(400, otherResp.getStatusCode().value());
    }

    @Test
    void returns401WhenUnauthenticatedAnd403ForBusinessUserOnAvailableContexts() {
        var identity = new ActorIdentity();
        var memberships = mock(SystemMembershipQueryApi.class);
        var merchantPort = mock(AdminPorts.MerchantPort.class);
        var authPort = mock(AdminPorts.AuthorizationPort.class);
        var guard = mock(SystemAccessGuard.class);
        var service = new AdminContextService(identity, memberships, merchantPort, authPort, guard);

        // 1. Chưa xác thực -> 401 UNAUTHORIZED
        var unauthEx = assertThrows(ApiProblem.class, service::available);
        assertEquals(401, unauthEx.status().value());

        // 2. Business User (chỉ có role STAFF/GROUP_OWNER, không có System) -> 403 FORBIDDEN (không phải 503)
        setJwt("business-user-1", List.of("STAFF", "GROUP_OWNER"));
        when(merchantPort.availableMerchantContexts("business-user-1"))
                .thenThrow(ApiProblem.unavailable("Merchant integration adapter is not configured"));
        var businessEx = assertThrows(ApiProblem.class, service::available);
        assertEquals(403, businessEx.status().value());

        // 3. Có role System nhưng không có ACTIVE SystemMembership -> 403 FORBIDDEN
        setJwt("system-no-membership", List.of("System", "STAFF"));
        when(memberships.activeByKeycloakUserId("system-no-membership")).thenReturn(Optional.empty());
        var noMemEx = assertThrows(ApiProblem.class, service::available);
        assertEquals(403, noMemEx.status().value());

        // 4. System Actor hợp lệ (exact System + ACTIVE SystemMembership) -> 200 kể cả khi MerchantPort stub 503
        UUID memId = UUID.randomUUID();
        setJwt("system-admin-1", List.of("System", "STAFF"));
        when(memberships.activeByKeycloakUserId("system-admin-1"))
                .thenReturn(Optional.of(new AdminContracts.SystemMembershipView(
                        memId, "system-admin-1", "SYSTEM_ADMIN", "ACTIVE", 0L, Instant.now())));
        when(merchantPort.availableMerchantContexts("system-admin-1"))
                .thenThrow(ApiProblem.unavailable("Merchant integration adapter is not configured"));

        var available = service.available();
        assertEquals("system-admin-1", available.keycloakUserId());
        assertEquals(1, available.contexts().size());
        assertEquals("SYSTEM", available.contexts().get(0).membershipScope());
        assertEquals("SYSTEM_ADMIN", available.contexts().get(0).membershipType());
    }

    private static void setJwt(String subject, List<String> roles) {
        Jwt jwt = new Jwt(
                "token",
                Instant.now().minusSeconds(60),
                Instant.now().plusSeconds(300),
                Map.of("alg", "RS256"),
                Map.of(
                        "iss", "https://auth-banhangso.duckdns.org/realms/BanHangSo",
                        "sub", subject,
                        "email_verified", true,
                        "realm_access", Map.of("roles", roles)));
        var auth = new JwtAuthenticationToken(jwt, List.of());
        auth.setAuthenticated(true);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }
}
