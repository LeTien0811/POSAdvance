package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.ProductKind;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Sua Product (Dot 3B Commit 2c): PUT day du metadata + categoryId +
 * baseUomCode (doi base truoc giao dich, khoa sau giao dich) +
 * vatClassificationCode + anh ba trang thai. expectedVersion bat
 * buoc o service (thieu 400, lech 409); FE Merchant Commit 4 gui
 * version lay tu chi tiet san pham.
 * Truong null = giu nguyen (khong xoa khai bao nhu mau SYSTEM).
 */
public record ProductUpdateRequest(
        @Size(max = 255) String name,
        @Size(max = 2000) String description,
        @Size(max = 64) String sku,
        @Size(max = 64) String barcode,
        @Size(max = 32) String unitCode,
        @Pattern(regexp = "(?i)ACTIVE|INACTIVE", message = "status chi nhan ACTIVE hoac INACTIVE")
        String status,
        ProductKind productKind,
        Boolean trackInventory,
        ProductType productType,
        String categoryId,
        @Size(max = 32) String baseUomCode,
        @Size(max = 32) String vatClassificationCode,
        String vatClassification,
        String imageAction,
        String imagePublicId,
        String imageSecureUrl,
        Long expectedVersion,
        @Size(max = 500) String reason) {

    /** expectedVersion bat buoc o service (thieu 400, lech 409). */
    public Long requireExpectedVersion() {
        return expectedVersion;
    }

    /** Constructor tuong thich caller/FE cu. */
    public ProductUpdateRequest(String name, String description, String sku, String barcode,
            String unitCode, String status, ProductKind productKind,
            Boolean trackInventory, ProductType productType) {
        this(name, description, sku, barcode, unitCode, status, productKind,
                trackInventory, productType, null, null, null, null, null, null, null,
                null, null);
    }
}
