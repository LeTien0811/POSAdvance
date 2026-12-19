package com.posadvance.platform.membership.internal.dto.invitation;

import java.time.Instant;
import java.time.LocalDate;

/** Phản hồi hợp nhất của facade mời theo WorkingContext cho cả ba đích. */
public record WorkingContextInvitationResponse(
        String invitationId,
        String targetScope,
        String targetId,
        String merchantId,
        String status,
        Instant expiresAt,
        Long version,
        String roleId,
        String email,
        String phone,
        LocalDate workingStart,
        LocalDate workingEnd,
        String timeZoneId) {
}
