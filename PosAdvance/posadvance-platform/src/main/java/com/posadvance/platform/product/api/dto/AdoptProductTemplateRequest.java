package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.ProductType;
import com.posadvance.platform.product.api.enums.ProductKind;
import com.posadvance.platform.product.api.enums.VatClassification;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

/**
 * Tham số adopt mẫu: giá/VAT/đơn vị do Merchant khai tường minh vì mẫu
 * tham chiếu không chứa giá bán (không tự bịa giá). categoryId để trống
 * thì dùng Category của mẫu.
 */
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
