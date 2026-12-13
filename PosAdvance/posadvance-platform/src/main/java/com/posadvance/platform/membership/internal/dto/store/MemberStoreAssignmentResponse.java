package com.posadvance.platform.membership.internal.dto.store;

import com.posadvance.platform.membership.internal.entity.MemberStoreAssignments;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MemberStoreAssignmentResponse {

    private String assignmentId;
    private String storeId;
    private String membershipId;
    private String status;
    private Instant effectiveFrom;
    private Instant effectiveTo;
    private Instant createdAt;

    public static MemberStoreAssignmentResponse fromEntity(MemberStoreAssignments entity) {
        if (entity == null)
            return null;
        return MemberStoreAssignmentResponse.builder()
                .assignmentId(entity.getAssignmentId())
                .storeId(entity.getStoreId())
                .membershipId(entity.getMembershipId())
                .status(entity.getWorkingStatus())
                .effectiveFrom(entity.getFirstActivatedAt())
                .effectiveTo(entity.getEndedAt())
                .createdAt(entity.getAssignedAt())
                .build();
    }
}
