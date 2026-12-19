package com.posadvance.platform.category.api.dto;

/**
 * Projection nhẹ của Category cho module khác (Product/Pricing/POS),
 * Commit 2a Category đợt 1. Chỉ các cột hiển thị/chọn, không hydrate
 * entity hay lazy collection, không chứa dữ liệu tenant khác.
 */
public record CategorySummaryView(
        String categoryId,
        String code,
        String name,
        String status,
        boolean initialCategory,
        Integer sortOrder,
        String activityCode) {
}
