package com.example.GateWayFintech.config;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.ReactiveRedisOperations;

import reactor.core.publisher.Mono;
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

    @Test
    @SuppressWarnings("unchecked")
    void corruptHashWithoutCreationTimeIsDeletedDirectlyAndTreatedAsAbsent() {
        ReactiveRedisOperations<String, Object> operations =
                mock(ReactiveRedisOperations.class);
        when(operations.delete("spring:session:sessions:zombie-1"))
                .thenReturn(Mono.just(true));
        var mapper = new RedisSessionConfig.SafeRedisSessionMapper(
                operations, "spring:session");

        var result = mapper.apply("zombie-1", Map.of()).block();

        assertNull(result);
        verify(operations).delete("spring:session:sessions:zombie-1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void validHashStillMapsThroughDelegate() {
        ReactiveRedisOperations<String, Object> operations =
                mock(ReactiveRedisOperations.class);
        var mapper = new RedisSessionConfig.SafeRedisSessionMapper(
                operations, "spring:session");
        long now = System.currentTimeMillis();

        var result = mapper.apply("session-1", Map.of(
                "creationTime", now,
                "lastAccessedTime", now,
                "maxInactiveInterval", 1800)).block();

        assertEquals("session-1", result.getId());
    }
}
