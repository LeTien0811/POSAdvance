package com.posadvance.platform.membership.api.dto;

import java.time.Instant;
import com.posadvance.platform.common.enums.MembershipScope;
import com.posadvance.platform.common.enums.MerchantRolesType;
import com.posadvance.platform.membership.internal.enums.WorkingStatus;


public record MerchantAssignmentWorkingMemberDto(
                String memberMerchantAssignmentId,
                String merchantId,
                String memberId,
                MerchantRolesType membershipType,
                MembershipScope workingScope,
                WorkingStatus workingStatus,
                String assignedBy,
                String invitationId,
                Instant firstActivatedAt,
                Instant endedAt,
                long version
                ) {
}
