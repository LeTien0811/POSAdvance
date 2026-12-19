package com.posadvance.platform.category.api.dto;

import java.util.List;

/**
 * Phương án C copy-on-customize (Commit 4/7, 2c Category đợt 1, mục
 * 4.1/4.3): sao chép một Category SYSTEM ACTIVE thành Category riêng
 * của Merchant trong WorkingContext. {@code code} là mã mới của bản
 * sao, không được bắt đầu {@code SYS_}; {@code productIds} là các
 * Product được chọn chuyển sang bản sao (khử trùng ở service, rỗng
 * được phép, lẫn Product của Merchant khác hoặc không gắn Category
 * nguồn thì rollback toàn bộ). Bản gốc SYSTEM bất biến.
 */
public record CategoryCopyCustomizeRequest(
        String code,
        String name,
        String description,
        String activityCode,
        Integer sortOrder,
        List<String> productIds) {
}
