package com.example.GateWayFintech.config;

import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.config.EnableWebFlux;
import com.example.GateWayFintech.security.MobileOneTimeCodeService;
import reactor.core.publisher.Mono;

/**
 * Kiểm thử bảo mật biên BFF của GateWayFintech trên SecurityWebFilterChain thật
 * (Task 4):
 * - Phiên Merchant và System đã xác thực (JWT hợp lệ) đều bị chặn 403 trên
 * /api/internal/**,
 * /api/v1/internal/** và /actuator/** (ngoài health/info).
 * - CSRF bắt buộc X-XSRF-TOKEN khớp cookie XSRF-TOKEN: thiếu hoặc sai trả 403,
 * đúng vượt qua CSRF.
 */
@SpringJUnitConfig(classes = { SecurityConfig.class, SecurityBoundaryAndCsrfWebTest.TestAppConfig.class })
class SecurityBoundaryAndCsrfWebTest {

    private static final String MERCHANT_TOKEN = "merchant-valid-jwt";
    private static final String SYSTEM_TOKEN = "system-valid-jwt";

    @Configuration
    @EnableWebFlux
    static class TestAppConfig {
        @Bean
        MobileOneTimeCodeService mobileOneTimeCodeService() {
            return mock(MobileOneTimeCodeService.class);
        }

        @Bean
        static org.springframework.context.support.PropertySourcesPlaceholderConfigurer propertyConfigurer() {
            var p = new org.springframework.context.support.PropertySourcesPlaceholderConfigurer();
            var props = new java.util.Properties();
            props.setProperty("app.web-url", "http://localhost:4200");
            props.setProperty("app.mobile-url", "http://localhost:4201");
            p.setProperties(props);
            return p;
        }

        @Bean
        ReactiveClientRegistrationRepository clientRegistrationRepository() {
            return mock(ReactiveClientRegistrationRepository.class);
        }

        @Bean
        ReactiveJwtDecoder reactiveJwtDecoder() {
            return token -> {
                if (MERCHANT_TOKEN.equals(token)) {
                    return Mono.just(new Jwt(token, Instant.now().minusSeconds(60), Instant.now().plusSeconds(300),
                            Map.of("alg", "RS256"),
                            Map.of("sub", "merchant-user-1", "realm_access",
                                    Map.of("roles", List.of("MERCHANT_OWNER")))));
                }
                if (SYSTEM_TOKEN.equals(token)) {
                    return Mono.just(new Jwt(token, Instant.now().minusSeconds(60), Instant.now().plusSeconds(300),
                            Map.of("alg", "RS256"),
                            Map.of("sub", "system-admin-1", "realm_access", Map.of("roles", List.of("SYSTEM_ADMIN")))));
                }
                return Mono.error(new IllegalArgumentException("Invalid token"));
            };
        }

        @Bean
        DummyController dummyController() {
            return new DummyController();
        }
    }

    @RestController
    static class DummyController {
        @GetMapping("/api/v1/me")
        ResponseEntity<String> me() {
            return ResponseEntity.ok("ok");
        }

        @PostMapping("/api/v1/orders")
        ResponseEntity<String> createOrder() {
            return ResponseEntity.ok("created");
        }

        @GetMapping("/api/internal/identity/store/candidates")
        ResponseEntity<String> internalIdentity() {
            return ResponseEntity.ok("leaked");
        }

        @PostMapping("/api/v1/internal/machine/authorization")
        ResponseEntity<String> internalMachineAuth() {
            return ResponseEntity.ok("leaked");
        }

        @GetMapping("/api/v1/internal/membership-projections")
        ResponseEntity<String> internalProjection() {
            return ResponseEntity.ok("leaked");
        }

        @PostMapping("/api/internal/workflow/approve")
        ResponseEntity<String> internalWorkflow() {
            return ResponseEntity.ok("leaked");
        }

        @GetMapping("/actuator/env")
        ResponseEntity<String> actuatorEnv() {
            return ResponseEntity.ok("leaked");
        }
    }

    @Autowired
    private ApplicationContext context;

    private WebTestClient client;

    @BeforeEach
    void setUp() {
        this.client = WebTestClient.bindToApplicationContext(context).build();
    }

    @Test
    void authenticatedMerchantSessionIsDeniedAllInternalEndpoints() {
        client.get().uri("/api/internal/identity/store/candidates")
                .header("Authorization", "Bearer " + MERCHANT_TOKEN)
                .exchange().expectStatus().isForbidden();

        client.get().uri("/api/v1/internal/membership-projections")
                .header("Authorization", "Bearer " + MERCHANT_TOKEN)
                .exchange().expectStatus().isForbidden();

        client.get().uri("/actuator/env")
                .header("Authorization", "Bearer " + MERCHANT_TOKEN)
                .exchange().expectStatus().isForbidden();

        client.post().uri("/api/v1/internal/machine/authorization")
                .header("Authorization", "Bearer " + MERCHANT_TOKEN)
                .cookie("XSRF-TOKEN", "valid-csrf-token")
                .header("X-XSRF-TOKEN", "valid-csrf-token")
                .exchange().expectStatus().isForbidden();

        client.post().uri("/api/internal/workflow/approve")
                .header("Authorization", "Bearer " + MERCHANT_TOKEN)
                .cookie("XSRF-TOKEN", "valid-csrf-token")
                .header("X-XSRF-TOKEN", "valid-csrf-token")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    void authenticatedSystemSessionIsDeniedAllInternalEndpoints() {
        client.get().uri("/api/internal/identity/store/candidates")
                .header("Authorization", "Bearer " + SYSTEM_TOKEN)
                .exchange().expectStatus().isForbidden();

        client.get().uri("/api/v1/internal/membership-projections")
                .header("Authorization", "Bearer " + SYSTEM_TOKEN)
                .exchange().expectStatus().isForbidden();

        client.post().uri("/api/v1/internal/machine/authorization")
                .header("Authorization", "Bearer " + SYSTEM_TOKEN)
                .cookie("XSRF-TOKEN", "valid-csrf-token")
                .header("X-XSRF-TOKEN", "valid-csrf-token")
                .exchange().expectStatus().isForbidden();
    }

    @Test
    void unauthenticatedSpaXhrGets401LoginUrlNeverAuthRedirect() {
        // XHR của System Portal (Origin 4201, header tùy chỉnh) khi phiên hết
        // hạn phải nhận 401 + X-Auth-Login-Url, tuyệt đối không 302 sang
        // /oauth2/authorization hay Keycloak: trình duyệt theo redirect bằng
        // XHR sẽ bị CORS chặn tại Keycloak và Portal báo SERVER_ERROR oan.
        client.get().uri("/api/v1/authorization/views")
                .header("Origin", "http://localhost:4201")
                .header("Referer", "http://localhost:4201/dashboard")
                .header("X-Requested-With", "XMLHttpRequest")
                .header("X-Membership-Domain", "SYSTEM")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals("X-Auth-Login-Url", "/oauth2/authorization/keycloak")
                .expectHeader().doesNotExist("Location");
    }

    @Test
    void unauthenticatedTopLevelNavigationStillRedirectsToGatewayLogin() {
        // Điều hướng top-level (không phải XHR/API) vẫn redirect qua Gateway
        // tới /oauth2/authorization/keycloak như cũ.
        client.get().uri("/dashboard")
                .header("Accept", "text/html")
                .exchange()
                .expectStatus().is3xxRedirection()
                .expectHeader().valueEquals("Location", "/oauth2/authorization/keycloak");
    }

    @Test
    void csrfRejectsMissingAndInvalidTokenAndAcceptsValidTokenForBrowserCookieRequests() {
        // Phiên BFF cookie trình duyệt không gửi Authorization: Bearer -> bắt buộc kiểm
        // tra CSRF.
        // 1. Missing CSRF token -> 403 Forbidden
        client.post().uri("/api/v1/orders")
                .exchange().expectStatus().isForbidden();

        // 2. Invalid/mismatched CSRF token -> 403 Forbidden
        client.post().uri("/api/v1/orders")
                .cookie("XSRF-TOKEN", "expected-token-123")
                .header("X-XSRF-TOKEN", "wrong-token-999")
                .exchange().expectStatus().isForbidden();

        // 3. Valid matching CSRF cookie + header -> vượt qua bộ lọc CSRF, đi tiếp tới
        // xác thực (401 chứ không 403 CSRF)
        client.post().uri("/api/v1/orders")
                .cookie("XSRF-TOKEN", "expected-token-123")
                .header("X-XSRF-TOKEN", "expected-token-123")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals("X-Auth-Login-Url", "/oauth2/authorization/keycloak");
    }
}
