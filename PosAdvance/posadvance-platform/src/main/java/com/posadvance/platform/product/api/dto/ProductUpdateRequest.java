package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.ProductKind;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Sua Product; productType enum co dinh, bo trong = giu nguyen. */
public record ProductUpdateRequest(
        @Size(max = 255) String name,
        @Size(max = 2000) String description,
        @Size(max = 100) String sku,
        @Size(max = 100) String barcode,
        @Size(max = 50) String unitCode,
        @Pattern(regexp = "(?i)ACTIVE|INACTIVE", message = "status chi nhan ACTIVE hoac INACTIVE")
        String status,
        ProductKind productKind,
        Boolean trackInventory,
        ProductType productType) {
}
