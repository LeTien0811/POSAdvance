package com.example.GateWayFintech.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.http.server.RequestPath;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.web.server.ServerWebExchange;

// Contract: matcher phải trả Mono<MatchResult>; chỉ POST exchange được miễn CSRF.
class SecurityConfigCsrfMatcherTest {

    private ServerWebExchange exchange(HttpMethod method, String path) {
        ServerWebExchange exchange = mock(ServerWebExchange.class);
        ServerHttpRequest request = mock(ServerHttpRequest.class);
        RequestPath requestPath = mock(RequestPath.class);
        when(exchange.getRequest()).thenReturn(request);
        when(request.getMethod()).thenReturn(method);
        when(request.getPath()).thenReturn(requestPath);
        when(requestPath.value()).thenReturn(path);
        return exchange;
    }

    private boolean matches(HttpMethod method, String path) {
        ServerWebExchangeMatcher.MatchResult result =
                SecurityConfig.csrfProtectionMatcher().matches(exchange(method, path)).block();
        return result != null && result.isMatch();
    }

    @Test
    void mutationRequiresCsrf() {
        assertTrue(matches(HttpMethod.POST, "/api/v1/orders"));
        assertTrue(matches(HttpMethod.DELETE, "/api/v1/auth/logout"));
    }

    @Test
    void internalSessionEndpointsExemptOnlyExactPostPaths() {
        assertFalse(matches(HttpMethod.POST, "/internal/session-refresh"));
        assertFalse(matches(HttpMethod.POST, "/internal/session-revoke"));
        assertTrue(matches(HttpMethod.DELETE, "/internal/session-revoke"));
        assertTrue(matches(HttpMethod.POST, "/internal/session-revoke/extra"));
        assertTrue(matches(HttpMethod.POST, "/internal/other"));
    }

    @Test
    void patchRenewalEditRequiresCsrf() {
        // Commit 6/6: PATCH sửa đơn gia hạn là mutation, không được miễn CSRF.
        assertTrue(matches(HttpMethod.PATCH, "/api/v1/memberships/working/renewals/renewal-1"));
        assertTrue(SecurityConfig.requiresCsrfProtection(
                HttpMethod.PATCH, "/api/v1/memberships/working/renewals/renewal-1"));
    }

    @Test
    void corsAllowsPatchContextAndIdempotencyHeaders() {
        // Facade mời gửi Idempotency-Key + X-Context-*/X-Merchant-Id, sửa gia
        // hạn dùng PATCH: thiếu một trong các mục này preflight chặn FE.
        var config = new SecurityConfig(
                mock(ReactiveClientRegistrationRepository.class),
                "http://localhost:4200", "http://localhost:4201");
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.options("/api/v1/membership-invitations").build());
        var cors = config.corsConfigurationSource().getCorsConfiguration(exchange);
        org.junit.jupiter.api.Assertions.assertNotNull(cors);
        assertTrue(cors.getAllowedMethods().contains("PATCH"));
        assertTrue(cors.getAllowedHeaders().contains("Idempotency-Key"));
        assertTrue(cors.getAllowedHeaders().contains("X-Context-Type"));
        assertTrue(cors.getAllowedHeaders().contains("X-Context-Id"));
        assertTrue(cors.getAllowedHeaders().contains("X-Merchant-Id"));
        assertTrue(cors.getAllowedHeaders().contains("X-XSRF-TOKEN"));
    }

    @Test
    void mobileExchangeAndSafeMethodsExempt() {
        assertFalse(matches(HttpMethod.POST, "/api/v1/auth/mobile/exchange"));
        assertFalse(matches(HttpMethod.GET, "/api/v1/me"));
    }
}
