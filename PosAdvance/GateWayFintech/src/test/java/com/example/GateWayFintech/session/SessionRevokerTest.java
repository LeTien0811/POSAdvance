package com.example.GateWayFintech.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.session.data.redis.ReactiveRedisIndexedSessionRepository;

import reactor.core.publisher.Mono;

class SessionRevokerTest {

    private final ReactiveRedisIndexedSessionRepository sessions =
            mock(ReactiveRedisIndexedSessionRepository.class);
    private final SessionRevoker revoker = new SessionRevoker(sessions);

    @Test
    void deletesEverySessionOfSubjectOnly() {
        var sessionA = mock(ReactiveRedisIndexedSessionRepository.RedisSession.class);
        var sessionB = mock(ReactiveRedisIndexedSessionRepository.RedisSession.class);
        when(sessions.findByPrincipalName("subject-1"))
                .thenReturn(Mono.just(Map.of("sess-a", sessionA, "sess-b", sessionB)));
        when(sessions.deleteById(anyString())).thenReturn(Mono.empty());

        var result = revoker.revokeSessionsForSubject("subject-1", "corr-1").block();

        assertEquals(2, result.sessionsRevoked());
        assertEquals("subject-1", result.subject());
        verify(sessions).deleteById("sess-a");
        verify(sessions).deleteById("sess-b");
        verify(sessions, never()).findByPrincipalName("subject-2");
    }

    @Test
    void noSessionIsIdempotentSuccess() {
        when(sessions.findByPrincipalName("subject-1")).thenReturn(Mono.just(Map.of()));

        var first = revoker.revokeSessionsForSubject("subject-1", "corr-1").block();
        var second = revoker.revokeSessionsForSubject("subject-1", "corr-1").block();

        assertEquals(0, first.sessionsRevoked());
        assertEquals(0, second.sessionsRevoked());
        verify(sessions, never()).deleteById(anyString());
    }

    @Test
    void corruptSessionHashDoesNotReturnSuccess() {
        when(sessions.findByPrincipalName("subject-1")).thenReturn(Mono.error(
                new IllegalStateException("creationTime key must not be null")));

        assertThrows(IllegalStateException.class,
                () -> revoker.revokeSessionsForSubject("subject-1", "corr-2")
                        .block());
        verify(sessions, never()).deleteById(anyString());
    }
}
