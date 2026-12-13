package com.posadvance.platform.merchant.api.dto;

public record MerchantSummaryDto(
        String merchantId,
        String displayName,
        String taxCode,
        MerchantStatus status) {

    public boolean isActive() {
        return status == MerchantStatus.ACTIVE;
    }

}
