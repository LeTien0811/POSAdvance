package com.posadvance.platform.membership.internal.dto.membership;

import java.time.LocalDateTime;
import java.util.List;

import com.posadvance.platform.common.spi.dto.MembershipRoleLabelDto;
import com.posadvance.platform.membership.internal.dto.store.MemberStoreResponse;

import lombok.Builder;

@Builder
public record MembershipResponse(
                String membershipId,
                String firstName,
                String lastName,
                String email,
                String phone,
                String status,
                String membershipType,
                LocalDateTime joinedAt,
                List<MembershipRoleLabelDto> roles,
                List<MemberStoreResponse> stores) {
}