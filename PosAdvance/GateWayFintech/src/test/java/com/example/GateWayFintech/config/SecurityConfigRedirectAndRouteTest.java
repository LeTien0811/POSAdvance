package com.example.GateWayFintech.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.net.URI;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import reactor.core.publisher.Mono;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;

/** Kiểm thử kiểm soát redirect origin và phòng chống open-redirect của SecurityConfig. */
class SecurityConfigRedirectAndRouteTest {

    private final SecurityConfig config = new SecurityConfig(
            mock(ReactiveClientRegistrationRepository.class),
            "http://localhost:4200",
            "http://localhost:4201");

    @Test
    void rejectsPrefixAttackAndExternalRedirects() {
        var prefixAttack = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/me")
                        .header("Referer", "http://localhost:4200.evil.com/phish")
                        .build());
        assertEquals("http://localhost:4200/dashboard", config.resolveSafePortalRedirect(prefixAttack));

        var userInfoAttack = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/me")
                        .header("Referer", "http://localhost:4200@evil.com/phish")
                        .build());
        assertEquals("http://localhost:4200/dashboard", config.resolveSafePortalRedirect(userInfoAttack));

        var externalAttack = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/me")
                        .header("Referer", "https://attacker.example/callback")
                        .build());
        assertEquals("http://localhost:4200/dashboard", config.resolveSafePortalRedirect(externalAttack));
    }

    @Test
    void preservesValidatedMerchantAndSystemPortalRedirects() {
        var merchantExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/me")
                        .header("Referer", "http://localhost:4200/orders?page=2#ignored")
                        .build());
        assertEquals("http://localhost:4200/orders?page=2", config.resolveSafePortalRedirect(merchantExchange));

        var systemExchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/api/v1/authorization/views")
                        .header("Referer", "http://localhost:4201/machine/jobs")
                        .build());
        assertEquals("http://localhost:4201/machine/jobs", config.resolveSafePortalRedirect(systemExchange));
    }

    @Test
    void resolvesLogoutOriginPerPortalWithoutLeakingOtherOrigins() {
        var systemLogout = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/logout")
                        .header("Origin", "http://localhost:4201")
                        .build());
        assertEquals("http://localhost:4201", config.resolveSafeLogoutOrigin(systemLogout));

        var spoofedLogout = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/logout")
                        .header("Origin", "http://localhost:4201.evil.com")
                        .build());
        assertEquals("http://localhost:4200", config.resolveSafeLogoutOrigin(spoofedLogout));
    }

    @Test
    void originMatcherEnforcesExactSchemeHostAndPort() {
        URI allowed = URI.create("http://localhost:4200");
        assertTrue(SecurityConfig.isSameOrigin(URI.create("http://localhost:4200/dashboard"), allowed));
        assertFalse(SecurityConfig.isSameOrigin(URI.create("http://localhost:4201/dashboard"), allowed));
        assertFalse(SecurityConfig.isSameOrigin(URI.create("https://localhost:4200/dashboard"), allowed));
        assertFalse(SecurityConfig.isSameOrigin(URI.create("http://127.0.0.1:4200/dashboard"), allowed));
    }

    @Test
    void corsAllowsPutFromSystemPortalOrigin() {
        var source = config.corsConfigurationSource();
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.options("/api/v1/system/members/member-1/basic-info")
                        .header("Origin", "http://localhost:4201")
                        .header("Access-Control-Request-Method", "PUT")
                        .header("Access-Control-Request-Headers",
                                "content-type,x-membership-domain,x-requested-with,x-xsrf-token")
                        .build());
        var cors = source.getCorsConfiguration(exchange);
        assertTrue(cors.checkOrigin("http://localhost:4201") != null);
        assertTrue(cors.checkHttpMethod(HttpMethod.PUT) != null);
        assertTrue(cors.checkHeaders(java.util.List.of(
                "Content-Type", "X-Membership-Domain", "X-Requested-With", "X-XSRF-TOKEN")) != null);
    }

    @Test
    void downstreamRequestDropsBrowserCorsHeadersAfterGatewayCheck() {
        var exchange = MockServerWebExchange.from(
                MockServerHttpRequest.put("/api/v1/system/members/member-1/basic-info")
                        .header(HttpHeaders.ORIGIN, "http://localhost:4201")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PUT")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "x-membership-domain")
                        .header("X-Membership-Domain", "SYSTEM")
                        .build());
        var captured = new java.util.concurrent.atomic.AtomicReference<org.springframework.web.server.ServerWebExchange>();
        GatewayFilterChain chain = downstream -> {
            captured.set(downstream);
            return Mono.empty();
        };

        config.stripBrowserCorsHeadersForDownstream().filter(exchange, chain).block();

        var downstreamHeaders = captured.get().getRequest().getHeaders();
        assertNull(downstreamHeaders.getFirst(HttpHeaders.ORIGIN));
        assertNull(downstreamHeaders.getFirst(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD));
        assertNull(downstreamHeaders.getFirst(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS));
        assertEquals("SYSTEM", downstreamHeaders.getFirst("X-Membership-Domain"));
    }

    @Test
    void csrfMatcherExemptsOnlyMobileExchangePost() {
        assertFalse(SecurityConfig.requiresCsrfProtection(HttpMethod.POST, "/api/v1/auth/mobile/exchange"));
        assertTrue(SecurityConfig.requiresCsrfProtection(HttpMethod.POST, "/api/v1/auth/mobile/exchange/"));
        assertTrue(SecurityConfig.requiresCsrfProtection(HttpMethod.POST, "/api/v1/auth/mobile/start"));
        assertTrue(SecurityConfig.requiresCsrfProtection(HttpMethod.DELETE, "/api/v1/auth/mobile/session"));
        assertTrue(SecurityConfig.requiresCsrfProtection(HttpMethod.POST, "/api/v1/orders"));
        assertFalse(SecurityConfig.requiresCsrfProtection(HttpMethod.GET, "/api/v1/orders"));
    }
}
