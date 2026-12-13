package com.posadvance.platform.product.api.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request HTTP sửa Product, ánh xạ sang {@link UpdateProductRequest} của
 * ProductWriteApi. Chỉ gồm trường ProductWriteApi thật sự ghi được:
 * Category, VAT, giá và trackInventory không có write API nên không nhận
 * ở đây (không giả lập đã lưu). Trường bỏ trống giữ nguyên giá trị cũ
 * (CleanNewEntityUtils.checkFieldUpdate); unitCode là base UOM cố định
 * từ lúc tạo (DEC-07) nên gửi khác giá trị hiện hành sẽ bị từ chối.
 * Không có merchantId: phạm vi Merchant suy từ actor đã xác minh.
 */
public record ProductUpdateRequest(
        @Size(max = 255) String name,
        @Size(max = 2000) String description,
        @Size(max = 100) String sku,
        @Size(max = 100) String barcode,
        @Size(max = 50) String unitCode,
        @Pattern(regexp = "(?i)ACTIVE|INACTIVE", message = "status chỉ nhận ACTIVE hoặc INACTIVE")
        String status) {
}
