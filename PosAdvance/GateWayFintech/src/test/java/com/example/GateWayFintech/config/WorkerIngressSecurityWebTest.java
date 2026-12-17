package com.example.GateWayFintech.config;

import static org.mockito.Mockito.mock;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.reactive.config.EnableWebFlux;
import com.example.GateWayFintech.security.MobileOneTimeCodeService;
import reactor.core.publisher.Mono;

/**
 * Kiểm thử bảo mật biên cổng /worker/v1/** dành riêng cho Hybrid AI Worker:
 * - Anonymous trả 401 (không redirect OAuth2).
 * - Token người dùng Merchant hoặc sai azp/sub/aud/scope/method/path đều trả
 * 403.
 * - Token worker hợp lệ đúng scope trên 4 đường POST allowlist được phép đi
 * qua.
 */
@SpringJUnitConfig(classes = {
                WorkerIngressConfig.class,
                SecurityConfig.class,
                WorkerIngressSecurityWebTest.TestAppConfig.class
})
class WorkerIngressSecurityWebTest {
        private static final String VALID_WORKER_TOKEN = "worker-valid-jwt";
        private static final String WRONG_SCOPE_WORKER_TOKEN = "worker-wrong-scope-jwt";
        private static final String USER_TOKEN = "merchant-user-jwt";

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
                        props.setProperty("app.worker.enabled", "true");
                        props.setProperty("app.worker.client-id", "posadvance-hybrid-worker");
                        props.setProperty("app.worker.subject", "11111111-1111-1111-1111-111111111111");
                        props.setProperty("app.worker.audience", "posadvance-machine-service");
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
                                if (VALID_WORKER_TOKEN.equals(token)) {
                                        return Mono.just(new Jwt(token, Instant.now().minusSeconds(30),
                                                        Instant.now().plusSeconds(300),
                                                        Map.of("alg", "RS256"),
                                                        Map.of(
                                                                        "sub", "11111111-1111-1111-1111-111111111111",
                                                                        "azp", "posadvance-hybrid-worker",
                                                                        "aud", List.of("posadvance-machine-service"),
                                                                        "scope",
                                                                        "machine.worker.heartbeat machine.worker.claim machine.worker.result")));
                                }
                                if (WRONG_SCOPE_WORKER_TOKEN.equals(token)) {
                                        return Mono.just(new Jwt(token, Instant.now().minusSeconds(30),
                                                        Instant.now().plusSeconds(300),
                                                        Map.of("alg", "RS256"),
                                                        Map.of(
                                                                        "sub", "11111111-1111-1111-1111-111111111111",
                                                                        "azp", "posadvance-hybrid-worker",
                                                                        "aud", List.of("posadvance-machine-service"),
                                                                        "scope", "machine.worker.heartbeat")));
                                }
                                if (USER_TOKEN.equals(token)) {
                                        return Mono.just(new Jwt(token, Instant.now().minusSeconds(30),
                                                        Instant.now().plusSeconds(300),
                                                        Map.of("alg", "RS256"),
                                                        Map.of(
                                                                        "sub", "22222222-2222-2222-2222-222222222222",
                                                                        "azp", "posadvance-gateway",
                                                                        "aud", List.of("posadvance-machine-service"),
                                                                        "scope", "openid profile email")));
                                }
                                return Mono.error(new IllegalArgumentException("Invalid token"));
                        };
                }

                @Bean
                DummyWorkerEndpoints dummyWorkerEndpoints() {
                        return new DummyWorkerEndpoints();
                }
        }

        @RestController
        static class DummyWorkerEndpoints {
                @PostMapping("/worker/v1/heartbeat")
                ResponseEntity<String> heartbeat() {
                        return ResponseEntity.ok("hb");
                }

                @PostMapping("/worker/v1/ai-requests/claim")
                ResponseEntity<String> claim() {
                        return ResponseEntity.ok("claim");
                }

                @PostMapping("/worker/v1/ai-requests/{id}/heartbeat")
                ResponseEntity<String> jobHeartbeat(@PathVariable String id) {
                        return ResponseEntity.ok("jhb");
                }

                @PostMapping("/worker/v1/ai-requests/{id}/result")
                ResponseEntity<String> jobResult(@PathVariable String id) {
                        return ResponseEntity.ok("res");
                }

                @GetMapping("/worker/v1/heartbeat")
                ResponseEntity<String> getHeartbeat() {
                        return ResponseEntity.ok("leaked");
                }

                @PostMapping("/worker/v1/admin")
                ResponseEntity<String> adminPath() {
                        return ResponseEntity.ok("leaked");
                }
        }

        @Autowired
        private ApplicationContext context;

        private WebTestClient client;

        @BeforeEach
        void setUp() {
                client = WebTestClient.bindToApplicationContext(context).build();
        }

        @Test
        void allowsOnlyFourPostWorkerRoutesWithExactIdentityAndScope() {
                String requestId = UUID.randomUUID().toString();

                // Anonymous -> 401 (không redirect)
                client.post().uri("/worker/v1/heartbeat")
                                .exchange()
                                .expectStatus().isUnauthorized();

                // User JWT không được gọi worker ingress -> 403
                client.post().uri("/worker/v1/heartbeat")
                                .header("Authorization", "Bearer " + USER_TOKEN)
                                .exchange()
                                .expectStatus().isForbidden();

                // Worker thiếu scope claim -> 403 trên /claim nhưng 200 trên /heartbeat
                client.post().uri("/worker/v1/ai-requests/claim")
                                .header("Authorization", "Bearer " + WRONG_SCOPE_WORKER_TOKEN)
                                .exchange()
                                .expectStatus().isForbidden();

                // Sai HTTP method (GET) hoặc path ngoài allowlist hoặc không phải UUID -> 403
                client.get().uri("/worker/v1/heartbeat")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange()
                                .expectStatus().isForbidden();
                client.post().uri("/worker/v1/admin")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange()
                                .expectStatus().isForbidden();
                client.post().uri("/worker/v1/ai-requests/not-a-uuid/result")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange()
                                .expectStatus().isForbidden();

                // Đúng worker identity + scope trên cả 4 đường POST -> 200
                client.post().uri("/worker/v1/heartbeat")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange().expectStatus().isOk();
                client.post().uri("/worker/v1/ai-requests/claim")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange().expectStatus().isOk();
                client.post().uri("/worker/v1/ai-requests/" + requestId + "/heartbeat")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange().expectStatus().isOk();
                client.post().uri("/worker/v1/ai-requests/" + requestId + "/result")
                                .header("Authorization", "Bearer " + VALID_WORKER_TOKEN)
                                .exchange().expectStatus().isOk();
        }
}
