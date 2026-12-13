package com.posadvance.platform.merchant.api.dto;

/**
 * Thông tin Store tối thiểu cho module khác đọc qua contract của Merchant.
 *
 * <p>Chỉ chứa định danh, Merchant sở hữu, tên hiển thị và trạng thái; không
 * thay thế kiểm tra ownership. Caller vẫn phải đối chiếu {@code merchantId}
 * với WorkingContext đã xác minh trước khi dùng dữ liệu này để cấp quyền
 * hoặc lọc phạm vi, và không được tin Store ID do client tự khai.
 *
 * @param storeId định danh Store
 * @param merchantId định danh Merchant sở hữu Store
 * @param storeName tên hiển thị của Store
 * @param status trạng thái Store dạng chuỗi, ví dụ ACTIVE hoặc INACTIVE
 */
public record StoreQueryDto(
        String storeId,
        String merchantId,
        String storeName,
        String status) {
}
