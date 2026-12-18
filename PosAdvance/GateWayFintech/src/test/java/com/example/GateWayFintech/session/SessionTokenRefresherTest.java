package com.example.GateWayFintech.session;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import com.example.GateWayFintech.session.SessionTokenRefresher.Outcome;

class SessionTokenRefresherTest {

    @Test
    void invalidGrantSkipsWithoutDestroyingSession() {
        var ex = WebClientResponseException.create(HttpStatus.BAD_REQUEST.value(), "Bad Request",
                HttpHeaders.EMPTY,
                "{\"error\":\"invalid_grant\"}".getBytes(StandardCharsets.UTF_8),
                StandardCharsets.UTF_8);
        assertEquals(Outcome.SKIPPED_INVALID_REFRESH_TOKEN,
                SessionTokenRefresher.classify(ex, "corr-1"));
    }

    @Test
    void serverErrorIsTransient() {
        var ex = WebClientResponseException.create(HttpStatus.SERVICE_UNAVAILABLE.value(),
                "Unavailable", HttpHeaders.EMPTY, new byte[0], StandardCharsets.UTF_8);
        assertEquals(Outcome.FAILED_TRANSIENT, SessionTokenRefresher.classify(ex, "corr-2"));
    }

    @Test
    void controllerRejectsMissingSecretConfiguration() {
        var controller = new InternalSessionRefreshController(null, null, "");
        var response = controller.refresh("anything",
                new InternalSessionRefreshController.RefreshRequest("subject-1", "corr", 1L))
                .block();
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
    }
}
