package com.posadvance.platform.membership.internal.dto.workspace;

public record MerchantWorkspaceResponse(
                String merchantId,
                String displayName,
                String membershipId,
                String membershipType) {
}