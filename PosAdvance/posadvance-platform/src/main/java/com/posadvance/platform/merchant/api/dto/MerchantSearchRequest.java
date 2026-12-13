package com.posadvance.platform.merchant.api.dto;

public record MerchantSearchRequest(
        String keyword,
        MerchantStatus status) {
}