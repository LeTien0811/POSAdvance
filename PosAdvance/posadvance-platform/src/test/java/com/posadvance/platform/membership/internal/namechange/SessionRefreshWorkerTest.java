package com.posadvance.platform.membership.internal.namechange;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class SessionRefreshWorkerTest {

    @Test
    void refreshRetryBackoffIsShortThreeAttempts() {
        assertEquals(Duration.ofSeconds(5), SessionRefreshWorker.delayForAttempt(1));
        assertEquals(Duration.ofSeconds(15), SessionRefreshWorker.delayForAttempt(2));
        assertEquals(Duration.ofSeconds(45), SessionRefreshWorker.delayForAttempt(3));
        assertEquals(3, SessionRefreshWorker.MAX_ATTEMPTS);
    }
}
