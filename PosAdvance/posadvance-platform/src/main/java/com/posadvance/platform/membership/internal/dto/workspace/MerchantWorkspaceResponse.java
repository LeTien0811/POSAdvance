package com.posadvance.platform.membership.internal.dto.workspace;

import com.posadvance.platform.common.context.MembershipDomain;

public record MerchantWorkspaceResponse(
        String merchantId,
        String displayName,
        String membershipId,
        String membershipType,
        MembershipDomain membershipDomain,
        String storeId) {

    /** Giữ tương thích với các caller/test cũ chưa truyền domain và storeId. */
    public MerchantWorkspaceResponse(
            String merchantId,
            String displayName,
            String membershipId,
            String membershipType) {
        this(merchantId, displayName, membershipId, membershipType, null, null);
    }
}