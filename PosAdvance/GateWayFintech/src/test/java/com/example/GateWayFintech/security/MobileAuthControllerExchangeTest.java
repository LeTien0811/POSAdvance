package com.example.GateWayFintech.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.session.WebSessionIdResolver;
import reactor.core.publisher.Mono;

/** Exchange phải ghi cookie qua bean WebSessionIdResolver hiện hữu, không tự dựng resolver. */
class MobileAuthControllerExchangeTest {

    @Test
    void exchangeSetsSessionCookieThroughConfiguredResolver() {
        MobileOneTimeCodeService codes = mock(MobileOneTimeCodeService.class);
        WebSessionIdResolver resolver = mock(WebSessionIdResolver.class);
        when(codes.redeem("code", "state-1234567890", "verifier"))
                .thenReturn(Mono.just("session-1"));
        MobileAuthController controller = new MobileAuthController(codes, resolver, false);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/mobile/exchange").build());

        var response = controller.exchange(
                new MobileAuthController.ExchangeRequest("code", "state-1234567890", "verifier"),
                exchange).block();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(resolver).setSessionId(exchange, "session-1");
    }

    @Test
    void exchangeRejectsInvalidCodeWithoutTouchingResolver() {
        MobileOneTimeCodeService codes = mock(MobileOneTimeCodeService.class);
        WebSessionIdResolver resolver = mock(WebSessionIdResolver.class);
        when(codes.redeem("bad", "state-1234567890", "verifier")).thenReturn(Mono.empty());
        MobileAuthController controller = new MobileAuthController(codes, resolver, false);
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.post("/api/v1/auth/mobile/exchange").build());

        var response = controller.exchange(
                new MobileAuthController.ExchangeRequest("bad", "state-1234567890", "verifier"),
                exchange).block();

        assertEquals(HttpStatus.UNAUTHORIZED, response.getStatusCode());
    }
}
