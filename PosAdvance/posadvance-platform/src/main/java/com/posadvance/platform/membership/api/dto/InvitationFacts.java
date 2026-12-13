package com.posadvance.platform.membership.api.dto;

import java.time.Instant;

import com.posadvance.platform.common.context.MembershipDomain;

public record InvitationFacts(
        MembershipDomain domain,
        String targetId,
        String issuerSubject,
        Long bindingVersion,
        String status,
        String acceptedMembershipId,
        String acceptedAssignmentId,
        Instant expiresAt,
        long version) {
}
