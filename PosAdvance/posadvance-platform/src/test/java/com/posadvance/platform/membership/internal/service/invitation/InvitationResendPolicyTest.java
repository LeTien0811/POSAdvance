package com.posadvance.platform.membership.internal.service.invitation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.posadvance.platform.common.exception.BusinessException;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

/** Không hồi sinh DECLINED/REVOKED, EXPIRED tạo mới, cooldown 5 phút. */
class InvitationResendPolicyTest {
    private final Instant now = Instant.parse("2026-12-19T05:00:00Z");

    @Test
    void declinedAndRevokedCannotBeRevived() {
        for (String status : new String[] {"DECLINED", "REVOKED", "ACCEPTED"}) {
            var ex = assertThrows(BusinessException.class, () -> InvitationResendPolicy.requireResendable(
                    status, now.plus(Duration.ofDays(1)), now.minus(Duration.ofHours(1)), now));
            assertEquals(HttpStatus.CONFLICT, ex.getStatus());
            assertEquals("INVITATION_REISSUE_NOT_ALLOWED", ex.getErrorCode());
        }
    }

    @Test
    void expiredRequiresNewInvitation() {
        var ex = assertThrows(BusinessException.class, () -> InvitationResendPolicy.requireResendable(
                "EXPIRED", now.minus(Duration.ofMinutes(1)), now.minus(Duration.ofDays(7)), now));
        assertEquals("INVITATION_EXPIRED_CREATE_NEW", ex.getErrorCode());
        // PENDING nhưng đã quá expiresAt cũng coi như hết hạn.
        assertThrows(BusinessException.class, () -> InvitationResendPolicy.requireResendable(
                "PENDING", now.minus(Duration.ofMinutes(1)), now.minus(Duration.ofDays(7)), now));
    }

    @Test
    void pendingResendHasFiveMinuteCooldown() {
        var ex = assertThrows(BusinessException.class, () -> InvitationResendPolicy.requireResendable(
                "PENDING", now.plus(Duration.ofDays(7)).minus(Duration.ofMinutes(2)),
                now.minus(Duration.ofMinutes(2)), now));
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, ex.getStatus());
        assertEquals("INVITATION_RESEND_COOLDOWN", ex.getErrorCode());
        // Sau cooldown gửi lại được.
        InvitationResendPolicy.requireResendable("PENDING", now.plus(Duration.ofDays(6)),
                now.minus(Duration.ofMinutes(6)), now);
    }
}
