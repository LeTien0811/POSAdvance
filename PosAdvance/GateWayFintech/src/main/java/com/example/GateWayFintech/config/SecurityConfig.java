package com.example.GateWayFintech.config;

import java.net.URI;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.SecurityWebFiltersOrder;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.authentication.RedirectServerAuthenticationEntryPoint;
import org.springframework.security.web.server.authentication.logout.ServerLogoutSuccessHandler;
import org.springframework.security.web.server.csrf.CookieServerCsrfTokenRepository;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestAttributeHandler;
import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.security.oauth2.client.oidc.web.server.logout.OidcClientInitiatedServerLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ReactiveClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.server.ServerOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.server.WebSessionServerOAuth2AuthorizedClientRepository;
import org.springframework.security.web.server.savedrequest.NoOpServerRequestCache;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.reactive.CorsConfigurationSource;
import org.springframework.web.cors.reactive.UrlBasedCorsConfigurationSource;
import org.springframework.web.server.ServerWebExchange;

import reactor.core.publisher.Mono;

@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Value("${app.web-url}")
    private String webUrl;

    @Value("${app.mobile-url}")
    private String mobileUrl;

    private String getBaseUrl(String url) {
        return url != null && url.endsWith("/") ? url.substring(0, url.length() - 1) : url;
    }

    private final ReactiveClientRegistrationRepository clientRegistrationRepository;

    public SecurityConfig(ReactiveClientRegistrationRepository clientRegistrationRepository) {
        this.clientRegistrationRepository = clientRegistrationRepository;
    }

    private ServerLogoutSuccessHandler oidcLogoutSuccessHandler() {
        OidcClientInitiatedServerLogoutSuccessHandler logoutSuccessHandler = new OidcClientInitiatedServerLogoutSuccessHandler(
                this.clientRegistrationRepository);
        logoutSuccessHandler.setPostLogoutRedirectUri(URI.create(getBaseUrl(webUrl)).toString());
        return logoutSuccessHandler;
    }

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {

        CookieServerCsrfTokenRepository csrfRepository = CookieServerCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookiePath("/");

        ServerCsrfTokenRequestAttributeHandler requestHandler = new ServerCsrfTokenRequestAttributeHandler();

        http.csrf(csrf -> csrf
                .csrfTokenRepository(csrfRepository)
                .csrfTokenRequestHandler(requestHandler))
                .cors(Customizer.withDefaults())
                .authorizeExchange(exchanges -> exchanges
                        .pathMatchers(org.springframework.http.HttpMethod.OPTIONS).permitAll()
                        .pathMatchers("/api/v1/public/**").permitAll()
                        .anyExchange().authenticated())
                .requestCache(cache -> cache.requestCache(NoOpServerRequestCache.getInstance()))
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
                                String targetUrl = session.getAttributeOrDefault("SPA_REDIRECT_URL",
                                        getBaseUrl(webUrl) + "/dashboard");
                                session.getAttributes().remove("SPA_REDIRECT_URL");

                                return session.save().then(Mono.defer(() -> {
                                    exchange.getResponse().setStatusCode(HttpStatus.FOUND);
                                    exchange.getResponse().getHeaders().setLocation(URI.create(targetUrl));
                                    return exchange.getResponse().setComplete();
                                }));
                            });
                        }))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .exceptionHandling(ex -> ex.authenticationEntryPoint((exchange, e) -> {
                    if (exchange.getRequest().getPath().value().startsWith("/api/")) {
                        String referer = exchange.getRequest().getHeaders().getFirst("Referer");
                        String safeRedirectUrl = (referer != null && (referer.startsWith(getBaseUrl(webUrl))
                                || referer.startsWith(getBaseUrl(mobileUrl))))
                                        ? referer
                                        : getBaseUrl(webUrl) + "/dashboard";

                        return exchange.getSession().flatMap(session -> {
                            session.getAttributes().put("SPA_REDIRECT_URL", safeRedirectUrl);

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

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration corsConfig = new CorsConfiguration();
        corsConfig.setAllowedOrigins(Arrays.asList(getBaseUrl(webUrl), getBaseUrl(mobileUrl)));
        corsConfig.setMaxAge(3600L);
        corsConfig.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH"));
        corsConfig.setAllowedHeaders(
                Arrays.asList("Origin", "Content-Type", "Accept", "Authorization", "X-XSRF-TOKEN", "X-Requested-With", "X-Merchant-Id"));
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
