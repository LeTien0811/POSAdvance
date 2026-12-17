package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** Tao Product nguyen tu; productType chi nhan enum co dinh ARCH-01B (gia tri la -> 400). */
public record ProductCreateRequest(
        @NotBlank @Size(max = 255) String name,
        @Size(max = 2000) String description,
        @Size(max = 100) String sku,
        @Size(max = 100) String barcode,
        @NotBlank @Size(max = 50) String unitCode,
        @NotBlank String categoryId,
        Boolean trackInventory,
        @NotNull VatClassification vatClassification,
        @NotNull @Positive BigDecimal initialPrice,
        PriceTaxBasis priceTaxBasis,
        @Size(min = 3, max = 3) String currencyCode,
        ProductKind productKind,
        ProductType productType) {
}
