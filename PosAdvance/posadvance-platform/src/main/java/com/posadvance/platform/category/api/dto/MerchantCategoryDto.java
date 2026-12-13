package com.posadvance.platform.category.api.dto;

import java.time.Instant;

public record MerchantCategoryDto(
        String merchantCategoryId,
        String categoryId,
        String merchantId,
        String createdBy,
        String updatedBy,
        Instant createdAt,
        Instant updatedAt) {
}
