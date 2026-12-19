package com.posadvance.platform.category.api.dto;

/**
 * Yêu cầu chuyển sản phẩm sang danh mục thay thế rồi ngừng kích hoạt
 * danh mục cũ (Commit 4/7, 2c, mục 4.4). {@code replacementCategoryId}
 * là Category SYSTEM ACTIVE dùng trực tiếp (không adopt) hoặc Category
 * riêng ACTIVE của chính Merchant; bỏ trống chỉ được phép khi Merchant
 * không còn Product nào (ACTIVE + INACTIVE) gắn danh mục nguồn.
 * {@code expectedVersion} bắt buộc (thiếu 400, lệch 409);
 * {@code reason} tùy chọn tối đa 500 ký tự sau trim.
 */
public record CategoryReplacementRequest(
        String replacementCategoryId,
        Long expectedVersion,
        String reason) {

    // Tương thích caller cũ trong repo; endpoint HTTP vẫn bắt buộc
    // expectedVersion ở service nên bản này sẽ bị 400 khi gọi qua API.
    public CategoryReplacementRequest(String replacementCategoryId) {
        this(replacementCategoryId, null, null);
    }
}
