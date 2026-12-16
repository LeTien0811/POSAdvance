package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.product.api.enums.ProductKind;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request HTTP sửa Product. Hỗ trợ cập nhật thông tin cơ bản và phân loại ProductKind
 * (kiểm tra capability và dependency fail-closed ở tầng service).
 * unitCode là base UOM cố định từ lúc tạo (DEC-07) nên gửi khác giá trị hiện hành sẽ bị từ chối.
 * Không có merchantId: phạm vi Merchant suy từ actor đã xác minh.
 */
public record ProductUpdateRequest(
        @Size(max = 255) String name,
        @Size(max = 2000) String description,
        @Size(max = 100) String sku,
        @Size(max = 100) String barcode,
        @Size(max = 50) String unitCode,
        @Pattern(regexp = "(?i)ACTIVE|INACTIVE", message = "status chỉ nhận ACTIVE hoặc INACTIVE")
        String status,
        ProductKind productKind,
        Boolean trackInventory) {

    /** Constructor tương thích ngược 6 tham số cho các caller/test cũ. */
    public ProductUpdateRequest(
            String name, String description, String sku, String barcode, String unitCode, String status) {
        this(name, description, sku, barcode, unitCode, status, null, null);
    }
}
