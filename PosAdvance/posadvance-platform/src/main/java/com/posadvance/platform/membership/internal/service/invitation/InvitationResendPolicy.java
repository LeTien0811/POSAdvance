package com.posadvance.platform.membership.internal.service.invitation;

import com.posadvance.platform.common.exception.BusinessException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.springframework.http.HttpStatus;

/**
 * Quy tắc gửi lại lời mời dùng chung cho cả ba đường Group/Staff/Store:
 * chỉ gửi lại khi còn PENDING và chưa hết hạn, cách lần gửi gần nhất ít
 * nhất 5 phút. DECLINED/REVOKED không hồi sinh, EXPIRED phải tạo lời mời
 * mới để đi lại phê duyệt và bằng chứng hiện hành.
 */
final class InvitationResendPolicy {
    static final Duration COOLDOWN = Duration.ofMinutes(5);
    static final Duration INVITATION_TTL = Duration.ofDays(7);

    private InvitationResendPolicy() {
    }

    static void requireResendable(String status, Instant expiresAt, Instant lastSentAt, Instant now) {
        if ("DECLINED".equals(status) || "REVOKED".equals(status)) {
            throw new BusinessException(
                    "Lời mời đã bị từ chối hoặc thu hồi nên không gửi lại được, vui lòng tạo lời mời mới.",
                    HttpStatus.CONFLICT, "INVITATION_REISSUE_NOT_ALLOWED");
        }
        if ("ACCEPTED".equals(status)) {
            throw new BusinessException("Lời mời đã được chấp nhận nên không gửi lại được.",
                    HttpStatus.CONFLICT, "INVITATION_REISSUE_NOT_ALLOWED");
        }
        if (!"PENDING".equals(status) || expiresAt == null || !expiresAt.isAfter(now)) {
            throw new BusinessException("Lời mời đã hết hạn, vui lòng tạo lời mời mới.",
                    HttpStatus.CONFLICT, "INVITATION_EXPIRED_CREATE_NEW");
        }
        Instant lastSent = lastSentAt != null ? lastSentAt : expiresAt.minus(INVITATION_TTL);
        Instant nextAllowed = lastSent.plus(COOLDOWN);
        if (now.isBefore(nextAllowed)) {
            long retryAfterSeconds = Math.max(1, Duration.between(now, nextAllowed).toSeconds());
            throw new BusinessException(
                    "Vừa gửi lời mời gần đây, vui lòng chờ thêm ít phút rồi gửi lại.",
                    HttpStatus.TOO_MANY_REQUESTS, "INVITATION_RESEND_COOLDOWN",
                    Map.of("retryAfterSeconds", retryAfterSeconds));
        }
    }
}
