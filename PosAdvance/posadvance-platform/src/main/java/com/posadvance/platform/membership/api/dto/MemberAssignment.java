package com.posadvance.platform.membership.api.dto;

import java.time.Instant;

import com.posadvance.platform.common.context.MembershipDomain;

public record MemberAssignment(
                MembershipDomain domain,
                String assignmentId,
                String memberId,
                String subject,
                String membershipType,
                String workingScope,
                String workingStatus,
                Instant firstActivatedAt,
                Instant endedAt,
                long version
        
        ) {
}