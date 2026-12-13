package com.posadvance.platform.membership.api.dto;

import java.time.Instant;
import com.posadvance.platform.membership.api.StoreMembershipType;
import com.posadvance.platform.membership.internal.enums.WorkingStatus;



public record StoreAssignmentWorkingMemberDto(
        String assignmentId,
        String storeId,
        String membershipId,
        StoreMembershipType membershipType,
        WorkingStatus workingStatus,
        String assignedBy,
        Instant assignedAt,
        Instant firstActivatedAt,
        Instant endedAt,
        long version,
        String sourceDomain,
        String merchantAssignmentId) {
}
