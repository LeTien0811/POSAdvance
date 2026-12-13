package com.posadvance.platform.membership.internal.dto.merchant;

import java.time.Instant;

import com.posadvance.platform.common.enums.MerchantRolesType;

public record StaffMerchantAssignmentResopnse(
                String merchantMembershipId,
                String merchantId,
                Instant createdAt,
                MerchantRolesType MemberType,
                String merchantMembershipAssignmentId,
                Long assignmentVersion,
                String workingScope,
                String workingStatus

) {

}
