package com.example.GateWayFintech.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RedisSessionConfigTest {
    @Test
    void cloudCookieIsSecureAndHostOnlyEvenOnTheInternalHttpHop() {
        var exchange = MockServerWebExchange.from(MockServerHttpRequest.get("http://localhost:8080/"));
        new RedisSessionConfig().webSessionIdResolver(true).setSessionId(exchange, "fixture");
        var cookie = exchange.getResponse().getCookies().getFirst("SESSION");

        assertTrue(cookie.isSecure());
        assertTrue(cookie.isHttpOnly());
        assertEquals("Lax", cookie.getSameSite());
        assertNull(cookie.getDomain());
    }
}
