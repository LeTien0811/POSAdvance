package com.example.IdentityProvisioningService.security;

import org.springframework.security.web.server.csrf.CsrfToken;
import org.springframework.security.web.server.csrf.ServerCsrfTokenRequestHandler;
import org.springframework.util.StringUtils;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

public class HeaderOnlyCsrfTokenRequestHandler implements ServerCsrfTokenRequestHandler {

    @Override
    public void handle(ServerWebExchange exchange, Mono<CsrfToken> csrfToken) {
        exchange.getAttributes().put(CsrfToken.class.getName(), csrfToken);
    }

    @Override
    public Mono<String> resolveCsrfTokenValue(ServerWebExchange exchange, CsrfToken csrfToken) {
        String tokenValue = exchange.getRequest().getHeaders().getFirst(csrfToken.getHeaderName());
        return StringUtils.hasText(tokenValue) ? Mono.just(tokenValue) : Mono.empty();
    }
}