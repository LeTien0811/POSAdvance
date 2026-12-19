package com.posadvance.platform.category.api.dto;

/**
 * Kết quả ngưng kèm thay thế danh mục hệ thống (Phase 1): danh mục đã
 * ngưng cùng số Product duy nhất và số mẫu sản phẩm đã chuyển sang
 * danh mục thay thế trong cùng transaction.
 */
public record SystemCategoryReplacementResult(
        SystemCategoryResponse category,
        int movedProductCount,
        int movedTemplateCount) {
}
