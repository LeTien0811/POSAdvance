package com.posadvance.platform.category.api.dto;

/**
 * Xem trước thay thế danh mục (Commit 2a Category đợt 1): số Product
 * của Merchant sẽ bị chuyển tách ACTIVE/INACTIVE trên assignment
 * canonical; affectedProductCount giữ tương thích JSON/caller cũ và
 * bằng totalCount. Điều kiện bắt chọn đích ở FE dựa totalCount &gt; 0,
 * không chỉ productCount ACTIVE trên danh sách.
 */
public record CategoryReplacementPreview(
        String categoryId,
        long affectedProductCount,
        long activeCount,
        long inactiveCount,
        long totalCount) {

    public CategoryReplacementPreview(String categoryId, long affectedProductCount) {
        this(categoryId, affectedProductCount, affectedProductCount, 0L, affectedProductCount);
    }

    public static CategoryReplacementPreview of(
            String categoryId, long activeCount, long inactiveCount) {
        long total = activeCount + inactiveCount;
        return new CategoryReplacementPreview(
                categoryId, total, activeCount, inactiveCount, total);
    }
}
