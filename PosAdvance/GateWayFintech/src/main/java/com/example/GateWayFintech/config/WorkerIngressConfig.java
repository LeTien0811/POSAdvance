package com.example.GateWayFintech.config;

import java.util.Arrays;
import java.util.Collection;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.cloud.gateway.route.builder.RouteLocatorBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationResult;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatchers;
import reactor.core.publisher.Mono;

/**
 * Cổng HTTPS chuyên biệt /worker/v1/** cho Hybrid AI Worker trên Fedora (GRADUATION-05):
 * - Tắt mặc định (app.worker.enabled=false) — fail-closed hoàn toàn cho tới khi Antigravity A nghiệm thu.
 * - Chỉ nhận Bearer JWT của confidential worker client đã ghim azp/sub/aud/scope; không dùng cookie/session BFF.
 * - Chỉ allowlist đúng 4 đường POST và ánh xạ trực tiếp sang handler nội bộ /api/v1/internal/worker/... của Machine.
 */
@Configuration
public class WorkerIngressConfig {
    private static final String UUID_REGEX =
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}";
    private static final Pattern AI_HEARTBEAT_PATH =
            Pattern.compile("^/worker/v1/ai-requests/" + UUID_REGEX + "/heartbeat$");
    private static final Pattern AI_RESULT_PATH =
            Pattern.compile("^/worker/v1/ai-requests/" + UUID_REGEX + "/result$");

    private final boolean enabled;
    private final String expectedClientId;
    private final String expectedSubject;
    private final String expectedAudience;

    public WorkerIngressConfig(
            @Value("${app.worker.enabled:false}") boolean enabled,
            @Value("${app.worker.client-id:}") String expectedClientId,
            @Value("${app.worker.subject:}") String expectedSubject,
            @Value("${app.worker.audience:posadvance-machine-service}") String expectedAudience) {
        this.enabled = enabled;
        this.expectedClientId = expectedClientId == null ? "" : expectedClientId.trim();
        this.expectedSubject = expectedSubject == null ? "" : expectedSubject.trim();
        this.expectedAudience = expectedAudience == null ? "" : expectedAudience.trim();
    }

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    public SecurityWebFilterChain workerSecurityWebFilterChain(ServerHttpSecurity http) {
        return http
                .securityMatcher(ServerWebExchangeMatchers.pathMatchers("/worker/v1/**"))
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((exchange, err) -> {
                            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
                            return exchange.getResponse().setComplete();
                        })
                        .accessDeniedHandler((exchange, err) -> {
                            exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                            return exchange.getResponse().setComplete();
                        }))
                .authorizeExchange(exchanges -> exchanges
                        .anyExchange().access((authenticationMono, context) -> {
                            var request = context.getExchange().getRequest();
                            String requiredScope = resolveRequiredScope(request.getMethod(), request.getPath().value());
                            if (!enabled || requiredScope == null || !hasConfiguredIdentity()) {
                                return Mono.just((AuthorizationResult) new AuthorizationDecision(false));
                            }
                            return authenticationMono
                                    .filter(auth -> auth instanceof JwtAuthenticationToken jwt && jwt.isAuthenticated())
                                    .cast(JwtAuthenticationToken.class)
                                    .map(jwt -> (AuthorizationResult) new AuthorizationDecision(matchesWorkerJwt(jwt, requiredScope)))
                                    .defaultIfEmpty(new AuthorizationDecision(false));
                        }))
                .build();
    }

    @Bean
    @ConditionalOnProperty(name = "app.worker.enabled", havingValue = "true")
    public RouteLocator workerRoutes(
            RouteLocatorBuilder builder,
            @Value("${gateway.machine-uri:}") String machineUri) {
        if (machineUri == null || machineUri.isBlank()) {
            throw new IllegalStateException("Thiếu gateway.machine-uri khi bật app.worker.enabled=true");
        }
        String target = machineUri.trim();
        return builder.routes()
                .route("hybrid-worker-heartbeat", r -> r
                        .method(HttpMethod.POST)
                        .and().path("/worker/v1/heartbeat")
                        .filters(f -> f.setPath("/api/v1/internal/worker/heartbeat"))
                        .uri(target))
                .route("hybrid-worker-claim", r -> r
                        .method(HttpMethod.POST)
                        .and().path("/worker/v1/ai-requests/claim")
                        .filters(f -> f.setPath("/api/v1/internal/worker/ai-requests/claim"))
                        .uri(target))
                .route("hybrid-worker-job-heartbeat", r -> r
                        .method(HttpMethod.POST)
                        .and().path("/worker/v1/ai-requests/{id}/heartbeat")
                        .filters(f -> f.rewritePath(
                                "^/worker/v1/ai-requests/(?<id>" + UUID_REGEX + ")/heartbeat$",
                                "/api/v1/internal/worker/ai-requests/${id}/heartbeat"))
                        .uri(target))
                .route("hybrid-worker-job-result", r -> r
                        .method(HttpMethod.POST)
                        .and().path("/worker/v1/ai-requests/{id}/result")
                        .filters(f -> f.rewritePath(
                                "^/worker/v1/ai-requests/(?<id>" + UUID_REGEX + ")/result$",
                                "/api/v1/internal/worker/ai-requests/${id}/result"))
                        .uri(target))
                .build();
    }

    static String resolveRequiredScope(HttpMethod method, String path) {
        if (method != HttpMethod.POST || path == null) {
            return null;
        }
        if ("/worker/v1/heartbeat".equals(path) || AI_HEARTBEAT_PATH.matcher(path).matches()) {
            return "machine.worker.heartbeat";
        }
        if ("/worker/v1/ai-requests/claim".equals(path)) {
            return "machine.worker.claim";
        }
        if (AI_RESULT_PATH.matcher(path).matches()) {
            return "machine.worker.result";
        }
        return null;
    }

    private boolean hasConfiguredIdentity() {
        return !expectedClientId.isBlank() && !expectedSubject.isBlank() && !expectedAudience.isBlank();
    }

    private boolean matchesWorkerJwt(JwtAuthenticationToken authentication, String requiredScope) {
        var claims = authentication.getToken().getClaims();
        if (!expectedClientId.equals(claims.get("azp")) || !expectedSubject.equals(claims.get("sub"))) {
            return false;
        }
        if (!containsAudience(claims.get("aud"), expectedAudience)) {
            return false;
        }
        Object scopeClaim = claims.get("scope");
        return scopeClaim instanceof String scopes
                && Arrays.asList(scopes.split(" ")).contains(requiredScope);
    }

    private static boolean containsAudience(Object claim, String audience) {
        if (claim instanceof String single) {
            return audience.equals(single);
        }
        return claim instanceof Collection<?> values
                && values.stream().allMatch(v -> v instanceof String s && !s.isBlank())
                && values.contains(audience);
    }
}
