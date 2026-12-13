package com.posadvance.platform.membership.api.dto;

import java.util.List;

import com.posadvance.platform.membership.internal.enums.AccountStatus;

// Id cua MEmber va nhung noi ma member duoc gan khong gian lam viec
public record MemberWorkingSpacesDto(
        String subject,
        String membershipId,
        AccountStatus status,
        long membershipVersion,
        List<MerchantAssignmentWorkingMemberDto> merchant,
        List<StoreAssignmentWorkingMemberDto> store) {

}
