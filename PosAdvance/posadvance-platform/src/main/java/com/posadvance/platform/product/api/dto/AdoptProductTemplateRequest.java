package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/**
 * DTO cua endpoint ghi cu POST /api/v1/product-templates/{id}/adopt,
 * da go o Dot 3B Commit 5 (DEC-PROD-01) sau audit caller sach.
 * Nhan mau chinh thuc: POST /api/v1/products/adopt. Record nay chi
 * con giu tam vi snapshot push khong xoa file; xoa o commit don
 * sau Owner UAT sach cung bang/cot cu. Khong them caller moi.
 *
 * @deprecated dung contract adopt mot buoc cua CustomerProductService.
 */
@Deprecated(forRemoval = true)
public record AdoptProductTemplateRequest(
        String categoryId,
        String sku,
        String barcode,
        String unitCode,
        Boolean trackInventory,
        @NotNull VatClassification vatClassification,
        @NotNull @Positive BigDecimal initialPrice,
        PriceTaxBasis priceTaxBasis,
        String currencyCode,
        ProductKind productKind,
        ProductType productType) {
}
