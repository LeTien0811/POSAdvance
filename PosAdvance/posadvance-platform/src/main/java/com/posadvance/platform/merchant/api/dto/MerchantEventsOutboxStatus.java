package com.posadvance.platform.merchant.api.dto;

import lombok.Getter;

@Getter
public enum MerchantEventsOutboxStatus {
    PENDING("PENDING"),
    SENTED("SENTED"),
    FAILED("FAILED"),
    PERMANENTLY_FAILED("PERMANENTLY_FAILED");

    private final String status;

    MerchantEventsOutboxStatus(String status) {
        this.status = status;
    }
}
