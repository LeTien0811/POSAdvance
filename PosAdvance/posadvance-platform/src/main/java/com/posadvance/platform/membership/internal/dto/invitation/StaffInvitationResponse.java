package com.posadvance.platform.membership.internal.dto.invitation;

import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

public record StaffInvitationResponse(
        String invitationId,
        String merchantId,
        String merchantName,
        String email,
        String firstName,
        String lastName,
        String phone,
        Map<String, Long> roleVersions,
        List<String> storeIds,
        String status,
        Instant expiresAt,
        String invitedBy,
        String acceptedMembershipId,
        String deliveryStatus,
        int deliveryAttempts,
        String deliveryErrorCode,
        Instant createdAt,
        Long version,
        boolean responseSupported,
        boolean declineSupported,
        LocalDate workingStart,
        LocalDate workingEnd,
        String timeZoneId) {
}
