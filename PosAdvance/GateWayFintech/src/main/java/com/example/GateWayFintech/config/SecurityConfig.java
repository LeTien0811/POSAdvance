package com.example.GateWayFintech.config;

import com.example.GateWayFintech.security.MobileOneTimeCodeService;

import java.net.URI;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.oauth2.client.oidc.web.server.logout.OidcClientInitiatedServerLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authentication.logout.ServerLogoutSuccessHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.security.web.server.util.matcher.ServerWebExchangeMatcher;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    static final String SPA_REDIRECT_SESSION_KEY = "SPA_REDIRECT_URL";
    private static final String OAUTH2_AUTHORIZATION_PREFIX = "/oauth2/authorization/";
    private static final String DEFAULT_PORTAL_PATH = "/dashboard";

    private final URI webOrigin;
    private final URI systemOrigin;
    private final URI mobileOrigin;
    private final ReactiveClientRegistrationRepository clientRegistrationRepository;
    private final MobileOneTimeCodeService mobileCodes;
    private final String mobileCallbackUri;

    @Autowired
    public SecurityConfig(
            ReactiveClientRegistrationRepository clientRegistrationRepository,
            @Value("${app.web-url}") String webUrl,
            @Value("${app.system-url:http://localhost:4201}") String systemUrl,
            @Value("${app.mobile-url}") String mobileUrl,
            MobileOneTimeCodeService mobileCodes,
            @Value("${app.mobile-callback-uri:posadvance://auth/callback}") String mobileCallbackUri) {
        this.clientRegistrationRepository = clientRegistrationRepository;
        this.mobileCodes = mobileCodes;
        this.mobileCallbackUri = mobileCallbackUri;
        this.webOrigin = parseAllowedOrigin(webUrl, "app.web-url");
        this.systemOrigin = parseAllowedOrigin(systemUrl, "app.system-url");
        this.mobileOrigin = parseAllowedOrigin(mobileUrl, "app.mobile-url");
    }

    // Constructor tương thích cho test/bean cũ: mobile auth tắt (mobileCodes null,
    // handler tự bỏ qua).
    public SecurityConfig(
            ReactiveClientRegistrationRepository clientRegistrationRepository,
            String webUrl,
            String systemUrl) {
        this(clientRegistrationRepository, webUrl, systemUrl, systemUrl, null, "posadvance://auth/callback");
    }

    // CSRF chỉ miễn đúng POST exchange (code một lần + state); mọi mutation khác
    // vẫn cần token.
    static boolean requiresCsrfProtection(HttpMethod method, String path) {
        boolean safeMethod = method == HttpMethod.GET || method == HttpMethod.HEAD
                || method == HttpMethod.OPTIONS || method == HttpMethod.TRACE;
        boolean mobileExchange = method == HttpMethod.POST
                && "/api/v1/auth/mobile/exchange".equals(path);
        // Endpoint nội bộ Core -> Gateway xác thực bằng shared secret riêng, không cookie/CSRF.
        // Chỉ miễn đúng hai path nội bộ phiên (refresh MB-05, revoke khóa/đình chỉ).
        boolean internalSession = method == HttpMethod.POST
                && ("/internal/session-refresh".equals(path)
                        || "/internal/session-revoke".equals(path));
        return !safeMethod && !mobileExchange && !internalSession;
    }

    // Contract Spring Security: ServerWebExchangeMatcher.matches trả
    // Mono<MatchResult>, không phải Mono<Boolean>. Lambda trả Boolean
    // không compile với requireCsrfProtectionMatcher(ServerWebExchangeMatcher).
    static ServerWebExchangeMatcher csrfProtectionMatcher() {
        return exchange -> requiresCsrfProtection(
                exchange.getRequest().getMethod(),
                exchange.getRequest().getPath().value())
                        ? ServerWebExchangeMatcher.MatchResult.match()
                        : ServerWebExchangeMatcher.MatchResult.notMatch();
    }

    /**
     * Request XHR/fetch của SPA (Merchant/System Portal) tới API: Gateway
     * tuyệt đối không trả redirect đăng nhập cho các request này. Trình
     * duyệt sẽ tự theo redirect bằng XHR sang Keycloak (cross-origin,
     * kèm header tùy chỉnh nên phát sinh preflight OPTIONS) và bị CORS
     * chặn vì Keycloak không cấp Access-Control-Allow-Origin cho Portal,
     * XHR nhận status 0 và Portal báo SERVER_ERROR oan. Thay vào đó trả
     * 401 + X-Auth-Login-Url để Portal điều hướng top-level qua Gateway
     * (/oauth2/authorization/keycloak), đúng luồng BFF.
     */
    static boolean isSpaApiRequest(ServerHttpRequest request) {
        String path = request.getPath().value();
        return path.startsWith("/api/")
                || "XMLHttpRequest".equalsIgnoreCase(
                        request.getHeaders().getFirst("X-Requested-With"));
    }

    /** Location redirect xác thực (Gateway authorization hoặc Keycloak auth). */
    static boolean isAuthRedirectLocation(String location) {
        return location != null
                && (location.startsWith(OAUTH2_AUTHORIZATION_PREFIX)
                        || location.contains("/protocol/openid-connect/auth"));
    }

    private static URI parseAllowedOrigin(String rawUrl, String propertyName) {
        if (rawUrl == null || rawUrl.isBlank()) {
            throw new IllegalStateException("Thiếu cấu hình origin bắt buộc: " + propertyName);
        }
        URI parsed = URI.create(rawUrl.trim());
        String scheme = parsed.getScheme();
        if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                || parsed.getHost() == null || parsed.getHost().isBlank() || parsed.getUserInfo() != null) {
            throw new IllegalStateException("Origin không hợp lệ cho " + propertyName);
        }
        return parsed;
    }

    private static int effectivePort(URI uri) {
        if (uri.getPort() >= 0) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    // So khớp chính xác (scheme, host, port) và từ chối userInfo để tránh bypass
    // dạng prefix như localhost:4200.evil.com.
    static boolean isSameOrigin(URI candidate, URI allowedOrigin) {
        if (candidate == null || allowedOrigin == null || !candidate.isAbsolute()) {
            return false;
        }
        if (candidate.getUserInfo() != null || candidate.getHost() == null || allowedOrigin.getHost() == null) {
            return false;
        }
        return candidate.getScheme().equalsIgnoreCase(allowedOrigin.getScheme())
                && candidate.getHost().equalsIgnoreCase(allowedOrigin.getHost())
                && effectivePort(candidate) == effectivePort(allowedOrigin);
    }

    static String toOriginString(URI origin) {
        StringBuilder sb = new StringBuilder();
        sb.append(origin.getScheme().toLowerCase()).append("://").append(origin.getHost().toLowerCase());
        if (origin.getPort() >= 0) {
            sb.append(':').append(origin.getPort());
        }
        return sb.toString();
    }

    private URI matchAllowedPortalOrigin(String rawHeader) {
        if (rawHeader == null || rawHeader.isBlank()) {
            return null;
        }
        try {
            URI parsed = URI.create(rawHeader.trim());
            if (isSameOrigin(parsed, webOrigin)) {
                return webOrigin;
            }
            if (isSameOrigin(parsed, systemOrigin)) {
                return systemOrigin;
            }
            if (isSameOrigin(parsed, mobileOrigin)) {
                return mobileOrigin;
            }
            return null;
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    // Xác định URL đích an toàn sau login cho đúng Portal phát sinh yêu cầu
    // (Merchant Portal hoặc System Portal).
    String resolveSafePortalRedirect(ServerWebExchange exchange) {
        String referer = exchange.getRequest().getHeaders().getFirst("Referer");
        URI matchedFromReferer = matchAllowedPortalOrigin(referer);
        if (matchedFromReferer != null) {
            URI parsed = URI.create(referer.trim());
            String path = (parsed.getRawPath() == null || parsed.getRawPath().isEmpty())
                    ? DEFAULT_PORTAL_PATH
                    : parsed.getRawPath();
            String query = parsed.getRawQuery() != null ? "?" + parsed.getRawQuery() : "";
            return toOriginString(matchedFromReferer) + path + query;
        }

        String origin = exchange.getRequest().getHeaders().getFirst("Origin");
        URI matchedFromOrigin = matchAllowedPortalOrigin(origin);
        if (matchedFromOrigin != null) {
            return toOriginString(matchedFromOrigin) + DEFAULT_PORTAL_PATH;
        }

        return toOriginString(webOrigin) + DEFAULT_PORTAL_PATH;
    }

    // Xác định origin trả về sau khi OIDC logout từ Portal gọi /api/v1/auth/logout.
    String resolveSafeLogoutOrigin(ServerWebExchange exchange) {
        URI matchedOrigin = matchAllowedPortalOrigin(exchange.getRequest().getHeaders().getFirst("Origin"));
        if (matchedOrigin != null) {
            return toOriginString(matchedOrigin);
        }
        URI matchedReferer = matchAllowedPortalOrigin(exchange.getRequest().getHeaders().getFirst("Referer"));
        if (matchedReferer != null) {
            return toOriginString(matchedReferer);
        }
        return toOriginString(webOrigin);
    }

    private ServerLogoutSuccessHandler oidcLogoutSuccessHandler() {
        OidcClientInitiatedServerLogoutSuccessHandler webLogout = new OidcClientInitiatedServerLogoutSuccessHandler(
                this.clientRegistrationRepository);
        webLogout.setPostLogoutRedirectUri(toOriginString(webOrigin));

        OidcClientInitiatedServerLogoutSuccessHandler mobileLogout = new OidcClientInitiatedServerLogoutSuccessHandler(
                this.clientRegistrationRepository);
        mobileLogout.setPostLogoutRedirectUri(toOriginString(mobileOrigin));

        String mobileBase = toOriginString(mobileOrigin);
        return (webFilterExchange, authentication) -> {
            String targetOrigin = resolveSafeLogoutOrigin(webFilterExchange.getExchange());
            if (mobileBase.equals(targetOrigin)) {
                return mobileLogout.onLogoutSuccess(webFilterExchange, authentication);
            }
            return webLogout.onLogoutSuccess(webFilterExchange, authentication);
        };
    }

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {

        CookieServerCsrfTokenRepository csrfRepository = CookieServerCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookiePath("/");
        if ("https".equalsIgnoreCase(webOrigin.getScheme()) || "https".equalsIgnoreCase(mobileOrigin.getScheme())) {
            csrfRepository.setCookieCustomizer(builder -> builder.secure(true));
        }

        ServerCsrfTokenRequestAttributeHandler requestHandler = new ServerCsrfTokenRequestAttributeHandler();

        http.csrf(csrf -> csrf
                .csrfTokenRepository(csrfRepository)
                .csrfTokenRequestHandler(requestHandler)
                // A1: app native chưa có cookie/CSRF khi đổi one-time code; code dùng một lần +
                // state là bằng chứng.
                .requireCsrfProtectionMatcher(csrfProtectionMatcher()));

        http.cors(Customizer.withDefaults()).cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(HttpMethod.OPTIONS).permitAll()
                        // Chặn tuyệt đối các endpoint nội bộ của Core và Machine tại BFF edge.
                        .pathMatchers("/api/internal/**", "/api/v1/internal/**").denyAll()
                        .pathMatchers("/actuator/health", "/actuator/health/**", "/actuator/info").permitAll()
                        .pathMatchers("/actuator/**").denyAll()
                        .pathMatchers("/api/v1/public/**").permitAll()
                        .pathMatchers("/api/v1/auth/mobile/start", "/api/v1/auth/mobile/exchange").permitAll()
                        .pathMatchers(HttpMethod.POST, "/internal/session-refresh",
                                "/internal/session-revoke").permitAll()
                        .anyExchange().authenticated())
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
                // Lưu Portal đích vào session nếu người dùng đi thẳng tới
                // /oauth2/authorization/* từ Portal mà chưa qua /api/* 401.
                .addFilterBefore((exchange, chain) -> {
                    String path = exchange.getRequest().getPath().value();
                    if (path.startsWith(OAUTH2_AUTHORIZATION_PREFIX)) {
                        URI fromHeader = matchAllowedPortalOrigin(
                                exchange.getRequest().getHeaders().getFirst("Referer"));
                        if (fromHeader == null) {
                            fromHeader = matchAllowedPortalOrigin(
                                    exchange.getRequest().getHeaders().getFirst("Origin"));
                        }
                        if (fromHeader != null) {
                            String candidate = resolveSafePortalRedirect(exchange);
                            return exchange.getSession().flatMap(session -> {
                                if (session.getAttribute(SPA_REDIRECT_SESSION_KEY) == null) {
                                    session.getAttributes().put(SPA_REDIRECT_SESSION_KEY, candidate);
                                    return session.save().then(chain.filter(exchange));
                                }
                                return chain.filter(exchange);
                            });
                        }
                    }
                    return chain.filter(exchange);
                }, SecurityWebFiltersOrder.CSRF)
                .addFilterAfter((exchange, chain) -> {
                    Mono<CsrfToken> csrfTokenMono = exchange.getAttribute(CsrfToken.class.getName());
                    if (csrfTokenMono != null) {
                        return csrfTokenMono
                                .doOnNext(CsrfToken::getToken)
                                .then(chain.filter(exchange));
                    }
                    return chain.filter(exchange);
                }, SecurityWebFiltersOrder.CSRF)
                .oauth2Login(oauth2 -> oauth2
                        .authenticationSuccessHandler((webFilterExchange, authentication) -> {
                            ServerWebExchange exchange = webFilterExchange.getExchange();
                            return exchange.getSession().flatMap(session -> {
                                String mobileState = session.getAttribute(MobileOneTimeCodeService.STATE_SESSION_KEY);
                                String mobileChallenge = session
                                        .getAttribute(MobileOneTimeCodeService.CHALLENGE_SESSION_KEY);
                                if (mobileState != null && mobileCodes != null) {
                                    session.getAttributes().remove(MobileOneTimeCodeService.STATE_SESSION_KEY);
                                    session.getAttributes().remove(MobileOneTimeCodeService.CHALLENGE_SESSION_KEY);
                                    if (!MobileOneTimeCodeService.isValidChallenge(mobileChallenge)) {
                                        // Thiếu PKCE challenge: không phát code, báo lỗi về app.
                                        return session.save().then(Mono.defer(() -> {
                                            exchange.getResponse().setStatusCode(HttpStatus.FOUND);
                                            exchange.getResponse().getHeaders().setLocation(URI.create(
                                                    mobileCallbackUri + "?error=pkce_challenge_missing&state="
                                                            + java.net.URLEncoder.encode(mobileState,
                                                                    java.nio.charset.StandardCharsets.UTF_8)));
                                            return exchange.getResponse().setComplete();
                                        }));
                                    }
                                    return session.save()
                                            .then(mobileCodes.issue(session.getId(), mobileState, mobileChallenge))
                                            .flatMap(code -> Mono.defer(() -> {
                                                String target = mobileCallbackUri + "?code=" + code
                                                        + "&state=" + java.net.URLEncoder.encode(mobileState,
                                                                java.nio.charset.StandardCharsets.UTF_8);
                                                exchange.getResponse().setStatusCode(HttpStatus.FOUND);
                                                exchange.getResponse().getHeaders().setLocation(URI.create(target));
                                                return exchange.getResponse().setComplete();
                                            }));
                                }
                                String rawStored = session.getAttribute(SPA_REDIRECT_SESSION_KEY);
                                session.getAttributes().remove(SPA_REDIRECT_SESSION_KEY);
                                URI validStored = matchAllowedPortalOrigin(rawStored);
                                String targetUrl = (validStored != null)
                                        ? rawStored
                                        : toOriginString(webOrigin) + DEFAULT_PORTAL_PATH;

                                return session.save().then(Mono.defer(() -> {
                                    exchange.getResponse().setStatusCode(HttpStatus.FOUND);
                                    exchange.getResponse().getHeaders().setLocation(URI.create(targetUrl));
                                    return exchange.getResponse().setComplete();
                                }));
                            });
                        }))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .exceptionHandling(ex -> ex.accessDeniedHandler((exchange, denied) -> {
                    exchange.getResponse().setStatusCode(HttpStatus.FORBIDDEN);
                    exchange.getResponse().getHeaders().add("X-Auth-Error", "FORBIDDEN");
                    return exchange.getResponse().setComplete();
                }).authenticationEntryPoint((exchange, e) -> {
                    // XHR của SPA luôn nhận 401 + X-Auth-Login-Url, không
                    // redirect (tránh XHR theo redirect sang Keycloak bị CORS).
                    // Chỉ điều hướng top-level (không phải XHR/API) mới redirect.
                    if (isSpaApiRequest(exchange.getRequest())) {
                        String safeRedirectUrl = resolveSafePortalRedirect(exchange);

                        return exchange.getSession().flatMap(session -> {
                            session.getAttributes().put(SPA_REDIRECT_SESSION_KEY, safeRedirectUrl);

                            return session.save().then(Mono.defer(() -> {
                                exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
                                exchange.getResponse().getHeaders().add("X-Auth-Login-Url",
                                        "/oauth2/authorization/keycloak");
                                return exchange.getResponse().setComplete();
                            }));
                        });
                    }
                    return new RedirectServerAuthenticationEntryPoint("/oauth2/authorization/keycloak")
                            .commence(exchange, e);
                }))
                .logout(logout -> logout
                        .logoutUrl("/api/v1/auth/logout")
                        .logoutSuccessHandler(oidcLogoutSuccessHandler()));

        return http.build();
    }

    /**
     * Chặn redirect xác thực lọt xuống tầng route (vd TokenRelay/authorized
     * client hết hạn hoặc downstream trả 302 sang Keycloak) đối với XHR của
     * SPA: đổi thành 401 + X-Auth-Login-Url ngay trước khi response commit,
     * để trình duyệt không bao giờ theo redirect bằng XHR sang Keycloak.
     * Portal nhận 401 sẽ điều hướng top-level qua Gateway để đăng nhập.
     */
    @Bean
    public GlobalFilter spaApiAuthRedirectGuard() {
        return (exchange, chain) -> {
            if (isSpaApiRequest(exchange.getRequest())) {
                exchange.getResponse().beforeCommit(() -> {
                    var response = exchange.getResponse();
                    HttpStatusCode status = response.getStatusCode();
                    String location = response.getHeaders().getFirst(HttpHeaders.LOCATION);
                    if (status != null && status.is3xxRedirection()
                            && isAuthRedirectLocation(location)) {
                        String safeRedirectUrl = resolveSafePortalRedirect(exchange);
                        return exchange.getSession().flatMap(session -> {
                            session.getAttributes().put(SPA_REDIRECT_SESSION_KEY, safeRedirectUrl);
                            return session.save().then(reactor.core.publisher.Mono.fromRunnable(() -> {
                                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                                response.getHeaders().remove(HttpHeaders.LOCATION);
                                response.getHeaders().remove(HttpHeaders.CONTENT_LENGTH);
                                response.getHeaders().set("X-Auth-Login-Url",
                                        "/oauth2/authorization/keycloak");
                            }));
                        });
                    }
                    return reactor.core.publisher.Mono.empty();
                });
            }
            return chain.filter(exchange);
        };
    }

    /**
     * CORS kết thúc tại BFF: sau khi Gateway đã xét Origin/CSRF, gỡ header
     * CORS của trình duyệt trước khi chuyển xuống Core/Machine. Nếu giữ
     * Origin (vd http://localhost:4201), Core xét CORS lần hai theo
     * app.cors-allowed-origins (mặc định rỗng) và trả 403
     * "Invalid CORS request" dù Gateway đã cho qua.
     */
    @Bean
    public GlobalFilter stripBrowserCorsHeadersForDownstream() {
        return (exchange, chain) -> {
            ServerHttpRequest downstreamRequest = exchange.getRequest().mutate()
                    .headers(headers -> {
                        headers.remove(HttpHeaders.ORIGIN);
                        headers.remove(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD);
                        headers.remove(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS);
                    })
                    .build();
            return chain.filter(exchange.mutate().request(downstreamRequest).build());
        };
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration corsConfig = new CorsConfiguration();
        corsConfig.setAllowedOrigins(Arrays.asList(toOriginString(webOrigin), toOriginString(systemOrigin), toOriginString(mobileOrigin)));
        corsConfig.setMaxAge(3600L);
        corsConfig.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        corsConfig.setAllowedHeaders(
                Arrays.asList("Origin", "Content-Type", "Accept", "Authorization", "X-XSRF-TOKEN", "X-Requested-With",
                        "X-Merchant-Id", "X-Store-Id", "X-Membership-Id", "X-Membership-Domain", "X-Context-Type", "X-Context-Id",
                        // Facade mời WorkingContext gửi Idempotency-Key; thiếu ở đây preflight chặn tạo lời mời.
                        "Idempotency-Key"));
        corsConfig.setAllowCredentials(true);
        corsConfig.setExposedHeaders(Arrays.asList("X-Auth-Login-Url"));

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", corsConfig);

        return source;
    }

    @Bean
    public ServerOAuth2AuthorizedClientRepository authorizedClientRepository() {
        return new WebSessionServerOAuth2AuthorizedClientRepository();
    }
}
