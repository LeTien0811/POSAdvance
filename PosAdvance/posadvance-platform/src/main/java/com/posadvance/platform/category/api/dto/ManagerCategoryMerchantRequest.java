package com.posadvance.platform.category.api.dto;

/**
 * Tạo/sửa Category riêng của Merchant. Sửa: {@code code} bất biến,
 * {@code expectedVersion} bắt buộc (thiếu 400, lệch 409, mục 4.4),
 * {@code reason} tùy chọn tối đa 500 ký tự sau trim (ghi audit).
 * Tạo: {@code expectedVersion}/{@code reason} bỏ qua, mã không được
 * bắt đầu {@code SYS_}.
 */
public record ManagerCategoryMerchantRequest(
                String code,
                String activityCode,
                String name,
                String status,
                String description,
                Integer sortOrder,
                Long expectedVersion,
                String reason) {

        // Tương thích caller cũ (tạo mới không cần expectedVersion).
        public ManagerCategoryMerchantRequest(String code, String activityCode, String name,
                        String status, String description, Integer sortOrder) {
                this(code, activityCode, name, status, description, sortOrder, null, null);
        }

        public ManagerCategoryMerchantRequest(String code, String activityCode, String name,
                        String status, String description, Integer sortOrder,
                        Long expectedVersion) {
                this(code, activityCode, name, status, description, sortOrder,
                        expectedVersion, null);
        }
}
