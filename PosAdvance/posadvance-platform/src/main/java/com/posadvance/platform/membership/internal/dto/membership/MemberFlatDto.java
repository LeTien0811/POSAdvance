package com.posadvance.platform.membership.internal.dto.membership;

import java.time.LocalDateTime;


public record MemberFlatDto(
        String membershipId,
        String firstName,
        String lastName,
        String email,
        String phone,
        String status,
        String membershipType,
        LocalDateTime joinedAt) {
}