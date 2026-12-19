package com.posadvance.platform.category.api.dto;

/**
 * Tạo/sửa Category SYSTEM (Commit 3/7, 2b Category đợt 1).
 * Tạo: {@code code} bắt buộc tiền tố SYS_ (không phân biệt hoa/thường),
 * {@code expectedVersion} bỏ qua. Sửa: {@code code} bất biến (gửi khác mã
 * hiện tại bị 400), {@code expectedVersion} bắt buộc (thiếu 400, lệch 409).
 * Metadata null = giữ nguyên khi sửa; activityCode/description rỗng =
 * xóa trắng khi sửa.
 */
public record SystemCategoryUpsertRequest(
        String code,
        String activityCode,
        String name,
        String description,
        Integer sortOrder,
        Long expectedVersion) {
}
