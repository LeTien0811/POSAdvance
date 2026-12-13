package com.posadvance.platform.merchant.api.dto;

/**
 * Current presentation only; never evidence of the Store's identity at sale
 * time.
 */
public record StoreReceiptPresentationDto(
                String merchantId,
                String storeId,
                String storeName,
                String header,
                String footer) {
}
