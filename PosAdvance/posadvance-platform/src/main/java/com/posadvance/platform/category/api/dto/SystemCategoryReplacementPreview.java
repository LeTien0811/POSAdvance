package com.posadvance.platform.category.api.dto;

/**
 * Xem trước thay thế danh mục hệ thống (Phase 1): breakdown phụ thuộc
 * toàn hệ thống chỉ gồm số tổng hợp, không lộ Chuỗi Kinh Doanh hay sản
 * phẩm nào. {@code replacementRequired} khi còn bất kỳ phụ thuộc nào
 * (Product ACTIVE/INACTIVE, mẫu sản phẩm PUBLISHED/trạng thái khác).
 */
public record SystemCategoryReplacementPreview(
        String categoryId,
        long activeProductCount,
        long inactiveProductCount,
        long publishedTemplateCount,
        long otherTemplateCount,
        long totalCount,
        boolean replacementRequired) {
}
