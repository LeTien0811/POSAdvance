package com.posadvance.platform.membership.api.dto;

import com.posadvance.platform.membership.internal.enums.AccountStatus;

// Lay dung khong gian lam viec cua member
public record MemberWorkingSpaceDto(
                String subject,
                String membershipType,
                String merchantId,
                String membershipId,
                String storeId,
                String membershipScope,
                boolean owner,
                boolean merchantViewAllowed,
                boolean businessViewAllowed,
                AccountStatus status) {

}
