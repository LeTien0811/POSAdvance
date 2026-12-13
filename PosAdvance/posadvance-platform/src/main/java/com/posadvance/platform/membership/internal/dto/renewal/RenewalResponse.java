package com.posadvance.platform.membership.internal.dto.renewal;

import com.posadvance.platform.membership.internal.enums.WorkingRenewalStatus;
import java.time.Instant;
import java.time.LocalDate;

public record RenewalResponse(String renewalId, String workingId, String memberId, String workingScope,
        String workingSpaceId, String roleId, LocalDate workingStart, LocalDate workingEnd, String timeZoneId,
        String description, WorkingRenewalStatus status, Long revision, String contentHash, Instant signedAt,
        Instant decidedAt, String decidedBy, String decisionReason, String newWorkingId, String previousRenewalId, Long version, String cancelledBy, String cancellationReason, Instant cancelledAt) {
}
