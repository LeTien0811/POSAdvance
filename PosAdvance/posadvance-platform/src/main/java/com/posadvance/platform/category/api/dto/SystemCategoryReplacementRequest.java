package com.posadvance.platform.category.api.dto;

/**
 * Ngưng danh mục hệ thống kèm thay thế (Phase 1):
 * {@code replacementCategoryId} là danh mục hệ thống ACTIVE khác, bắt
 * buộc khi preview còn phụ thuộc; {@code reason} bắt buộc 1..500 ký tự
 * sau trim; {@code expectedVersion} bắt buộc (thiếu 400, lệch 409).
 */
public record SystemCategoryReplacementRequest(
        String replacementCategoryId,
        Long expectedVersion,
        String reason) {
}
