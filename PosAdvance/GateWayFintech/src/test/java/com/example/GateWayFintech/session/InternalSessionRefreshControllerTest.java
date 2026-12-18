package com.example.GateWayFintech.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import reactor.core.publisher.Mono;

class InternalSessionRefreshControllerTest {

    private final SessionTokenRefresher refresher = mock(SessionTokenRefresher.class);
    private final SessionRevoker revoker = mock(SessionRevoker.class);
    private final InternalSessionRefreshController controller =
            new InternalSessionRefreshController(refresher, revoker, "test-internal-token");

    private InternalSessionRefreshController.RevokeRequest revokeRequest(String subject) {
        return new InternalSessionRefreshController.RevokeRequest(subject, "corr-1", null);
    }

    @Test
    void revokeWithSharedSecretReturns200EvenWithoutSessions() {
        when(revoker.revokeSessionsForSubject("subject-1", "corr-1"))
                .thenReturn(Mono.just(new SessionRevoker.RevokeResult("subject-1", "corr-1", 0)));

        var response = controller.revoke("test-internal-token", revokeRequest("subject-1"))
                .block();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        verify(revoker).revokeSessionsForSubject("subject-1", "corr-1");
        verify(refresher, never()).refreshSessionsForSubject("subject-1", "corr-1");
    }

    @Test
    void revokeRejectsWrongOrMissingToken() {
        assertEquals(HttpStatus.FORBIDDEN,
                controller.revoke("wrong-token", revokeRequest("subject-1"))
                        .block().getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN,
                controller.revoke(null, revokeRequest("subject-1"))
                        .block().getStatusCode());
        verify(revoker, never()).revokeSessionsForSubject("subject-1", "corr-1");
    }

    @Test
    void revokeRejectsBlankSubjectAndUnconfiguredSecret() {
        assertEquals(HttpStatus.BAD_REQUEST,
                controller.revoke("test-internal-token", revokeRequest(" "))
                        .block().getStatusCode());

        var unconfigured = new InternalSessionRefreshController(refresher, revoker, "");
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE,
                unconfigured.revoke("test-internal-token", revokeRequest("subject-1"))
                        .block().getStatusCode());
        verify(revoker, never()).revokeSessionsForSubject("subject-1", "corr-1");
    }

    @Test
    void refreshStillRoutesToRefresherOnly() {
        when(refresher.refreshSessionsForSubject("subject-1", "corr-1"))
                .thenReturn(Mono.just(new SessionTokenRefresher.RefreshResult(
                        "subject-1", "corr-1", 1, List.of("REFRESHED"))));

        var response = controller.refresh("test-internal-token",
                new InternalSessionRefreshController.RefreshRequest("subject-1", "corr-1", 7L))
                .block();

        assertEquals(HttpStatus.ACCEPTED, response.getStatusCode());
        verify(revoker, never()).revokeSessionsForSubject("subject-1", "corr-1");
    }
}
