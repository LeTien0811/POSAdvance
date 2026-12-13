package com.posadvance.platform.category.api.dto;

import java.time.Instant;

public record ProductCategoryDto(
        String productCategoryId,
        String categoryId,
        String productId,
        String createdBy,
        String updatedBy,
        Instant createdAt,
        Instant updatedAt) {
}
