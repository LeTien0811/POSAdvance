package com.posadvance.platform.membership.internal.namechange;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.Test;

class SessionRefreshWorkerTest {

    @Test
    void refreshRetryBackoffIsShortThreeAttempts() {
        assertEquals(Duration.ofSeconds(5), SessionRefreshWorker.delayForAttempt(1));
        assertEquals(Duration.ofSeconds(15), SessionRefreshWorker.delayForAttempt(2));
        assertEquals(Duration.ofSeconds(45), SessionRefreshWorker.delayForAttempt(3));
        assertEquals(3, SessionRefreshWorker.MAX_ATTEMPTS);
    }

    @Test
    void routesByEventType() {
        assertEquals("/internal/session-refresh",
                SessionRefreshWorker.pathForEventType("REFRESH"));
        assertEquals("/internal/session-revoke",
                SessionRefreshWorker.pathForEventType("REVOKE"));
        assertThrows(IllegalArgumentException.class,
                () -> SessionRefreshWorker.pathForEventType("UNKNOWN"));
        assertThrows(IllegalArgumentException.class,
                () -> SessionRefreshWorker.pathForEventType(null));
    }

    @Test
    void revokeOnlyWhileStillLockedOrSuspended() {
        Instant now = Instant.parse("2026-12-19T00:00:00Z");

        assertTrue(SessionRefreshWorker.shouldRevoke(
                "INACTIVE", "ADMIN_LOCK", null, now));
        assertTrue(SessionRefreshWorker.shouldRevoke(
                "SUSPENDED", null, now.plusSeconds(3600), now));
        // Không còn bản ghi membership: vẫn thu hồi cho chắc.
        assertTrue(SessionRefreshWorker.shouldRevoke(null, null, null, now));

        // Đã mở khóa / gỡ đình chỉ / đình chỉ hết hạn / INACTIVE vòng đời
        // thường: không đá phiên đăng nhập hợp lệ mới.
        assertFalse(SessionRefreshWorker.shouldRevoke("ACTIVE", null, null, now));
        assertFalse(SessionRefreshWorker.shouldRevoke(
                "INACTIVE", "LIFECYCLE", null, now));
        assertFalse(SessionRefreshWorker.shouldRevoke(
                "SUSPENDED", null, now.minusSeconds(1), now));
    }
}
