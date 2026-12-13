package com.posadvance.platform.product.api.dto;

import com.posadvance.platform.price.api.enums.PriceTaxBasis;
import com.posadvance.platform.product.api.enums.VatClassification;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * Request HTTP tạo Product nguyên tử (DEC-07), ánh xạ 1-1 sang
 * {@code AtomicProductCreateApi.Command}. Không có merchantId/storeId:
 * Merchant lấy từ WorkingContext của actor đã xác minh ở tầng service,
 * client không tự khai phạm vi tenant. trackInventory bỏ trống nghĩa là
 * theo dõi tồn (mặc định của form tạo); priceTaxBasis/currencyCode bỏ
 * trống dùng mặc định đã có trong AtomicProductCreateApiImpl
 * (INCLUSIVE_TAX/VND).
 */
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
        @Size(min = 3, max = 3) String currencyCode) {
}
