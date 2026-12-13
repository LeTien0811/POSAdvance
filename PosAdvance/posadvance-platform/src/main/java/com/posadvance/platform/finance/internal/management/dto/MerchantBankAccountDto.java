package com.posadvance.platform.finance.internal.management.dto;

import java.util.UUID;

/**
 * Safe DTO for Merchant Bank Account configuration.
 * Sensitive API keys and secrets are strictly excluded.
 * Bank account number is masked unless full view permission is granted.
 */
public record MerchantBankAccountDto(
        UUID id,
        String storeId,
        String storeName,
        String bankCode,
        String bankAccountNumberMasked,
        String bankAccountName,
        String payosStatus,
        boolean isLinked
) {
}

