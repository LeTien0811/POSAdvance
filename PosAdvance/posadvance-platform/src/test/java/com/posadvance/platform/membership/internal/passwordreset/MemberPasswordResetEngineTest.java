package com.posadvance.platform.membership.internal.passwordreset;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.posadvance.platform.common.exception.BusinessException;
import com.posadvance.platform.membership.internal.passwordreset.MemberPasswordResetEngine.PasswordResetRetryException;

/**
 * Unit test quyết định thuần của engine reset (commit 2/3): lý do,
 * che email ngắn, cooldown/trần và ánh xạ lỗi dispatch. Luồng DB thật
 * nằm ở MemberPasswordResetEnginePgTest.
 */
class MemberPasswordResetEngineTest {

    private static final Instant NOW = Instant.parse("2026-12-19T01:00:00Z");

    @Test
    void reasonTrimmedAndBounded() {
        assertEquals("quen mat khau",
                MemberPasswordResetEngine.requireReason("  quen mat khau  "));
        assertEquals("x".repeat(500),
                MemberPasswordResetEngine.requireReason("x".repeat(500)));
        for (String bad : new String[] { null, "", "   ", "x".repeat(501) }) {
            BusinessException ex = assertThrows(BusinessException.class,
                    () -> MemberPasswordResetEngine.requireReason(bad));
            assertEquals("MEMBER_REASON_REQUIRED", ex.getErrorCode());
            assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        }
    }

    @Test
    void shortEmailMaskingDoesNotRevealLocalPart() {
        assertEquals("•••@b.com", KeycloakPasswordResetAdapter.maskEmail("a@b.com"));
        assertEquals("a•••@b.com", KeycloakPasswordResetAdapter.maskEmail("ab@b.com"));
        assertEquals("ph•••@gmail.com",
                KeycloakPasswordResetAdapter.maskEmail("phuong@gmail.com"));
        assertEquals("•••", KeycloakPasswordResetAdapter.maskEmail("khong-co-at"));
    }

    @Test
    void cooldownFiveMinutesFromLatestCountedEvent() {
        assertNull(MemberPasswordResetEngine.cooldownRetryAt(null, NOW));
        assertNull(MemberPasswordResetEngine.cooldownRetryAt(
                NOW.minus(Duration.ofMinutes(5)), NOW));
        assertEquals(NOW.plus(Duration.ofMinutes(3)),
                MemberPasswordResetEngine.cooldownRetryAt(
                        NOW.minus(Duration.ofMinutes(2)), NOW));
    }

    @Test
    void memberCapFivePerDayRetryWhenOldestLeavesWindow() {
        List<Instant> four = IntStream.range(0, 4)
                .mapToObj(i -> NOW.minus(Duration.ofHours(i + 1L))).toList();
        assertNull(MemberPasswordResetEngine.capRetryAt(four,
                MemberPasswordResetEngine.MEMBER_CAP,
                MemberPasswordResetEngine.MEMBER_CAP_WINDOW, NOW));
        List<Instant> five = IntStream.range(0, 5)
                .mapToObj(i -> NOW.minus(Duration.ofHours(i + 1L))).toList();
        // Lần cũ nhất trong nhóm 5 cách đây 5h: suất trống sau 19h nữa.
        assertEquals(NOW.plus(Duration.ofHours(19)),
                MemberPasswordResetEngine.capRetryAt(five,
                        MemberPasswordResetEngine.MEMBER_CAP,
                        MemberPasswordResetEngine.MEMBER_CAP_WINDOW, NOW));
    }

    @Test
    void actorCapCountsActiveClaims() {
        List<Instant> nineteen = IntStream.range(0, 19)
                .mapToObj(i -> NOW.minus(Duration.ofMinutes(i + 1L))).toList();
        assertNull(MemberPasswordResetEngine.actorCapRetryAt(
                nineteen, List.of(), NOW));
        // 19 audit + 1 claim đang giữ = đủ trần 20; claim hết hạn sau
        // 30 giây sớm hơn mọi audit rời cửa sổ 1h.
        assertEquals(NOW.plusSeconds(30), MemberPasswordResetEngine
                .actorCapRetryAt(nineteen, List.of(NOW.plusSeconds(30)), NOW));
        // 19 audit + 2 claim: cần 2 suất trống, mốc là claim thứ hai.
        assertEquals(NOW.plusSeconds(90), MemberPasswordResetEngine
                .actorCapRetryAt(nineteen,
                        List.of(NOW.plusSeconds(30), NOW.plusSeconds(90)), NOW));
        List<Instant> twenty = IntStream.range(0, 20)
                .mapToObj(i -> NOW.minus(Duration.ofMinutes(i + 1L))).toList();
        assertEquals(NOW.plus(Duration.ofMinutes(40)),
                MemberPasswordResetEngine.actorCapRetryAt(twenty, List.of(), NOW));
    }

    @Test
    void cooldownExceptionCarriesRetryAtAndSeconds() {
        var ex = new PasswordResetRetryException("PASSWORD_RESET_COOLDOWN",
                HttpStatus.TOO_MANY_REQUESTS, NOW.plusSeconds(125), NOW);
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
        assertEquals(125, ex.retryAfterSeconds());
        assertEquals(NOW.plusSeconds(125).toString(),
                ex.getDetails().get("retryAt"));
        assertEquals(125L, ex.getDetails().get("retryAfterSeconds"));
    }

    @Test
    void dispatchErrorMapping() {
        assertMapping("MEMBER_EMAIL_MISSING", false, true, false, null,
                HttpStatus.CONFLICT);
        assertMapping("KEYCLOAK_USER_NOT_FOUND", false, true, false, null,
                HttpStatus.CONFLICT);
        assertMapping("KEYCLOAK_USER_DISABLED", false, true, false, null,
                HttpStatus.CONFLICT);
        // Redirect/SMTP phía Keycloak trả 400, 5xx và mơ hồ: 502.
        assertMapping("KEYCLOAK_HTTP_400", false, true, false, null,
                HttpStatus.BAD_GATEWAY);
        assertMapping("KEYCLOAK_HTTP_500", false, false, false, null,
                HttpStatus.BAD_GATEWAY);
        assertMapping("KEYCLOAK_SEND_AMBIGUOUS", true, false, false, null,
                HttpStatus.BAD_GATEWAY);
        // Credential admin và cấu hình reset: 503.
        assertMapping("KEYCLOAK_HTTP_401", false, false, true, null,
                HttpStatus.SERVICE_UNAVAILABLE);
        assertMapping("PASSWORD_RESET_REDIRECT_WITHOUT_CLIENT", false, true,
                false, null, HttpStatus.SERVICE_UNAVAILABLE);

        var rateLimited = MemberPasswordResetEngine.mapDispatch(
                new PasswordResetDispatchException("KEYCLOAK_HTTP_429",
                        false, false, false, 42L, null), NOW);
        assertTrue(rateLimited instanceof PasswordResetRetryException);
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, rateLimited.getStatus());
        assertEquals(42, ((PasswordResetRetryException) rateLimited)
                .retryAfterSeconds());
    }

    private void assertMapping(String code, boolean ambiguous, boolean permanent,
            boolean authFailure, Long retryAfter, HttpStatus expected) {
        BusinessException ex = MemberPasswordResetEngine.mapDispatch(
                new PasswordResetDispatchException(code, ambiguous, permanent,
                        authFailure, retryAfter, null), NOW);
        assertEquals(code, ex.getErrorCode());
        assertEquals(expected, ex.getStatus());
        assertEquals(ambiguous, ex.getDetails().get("ambiguous"));
    }
}
