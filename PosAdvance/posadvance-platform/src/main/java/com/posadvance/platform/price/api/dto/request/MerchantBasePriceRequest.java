package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantBasePriceRequest {

        private String merchantProductId;

    @NotNull(message = "Giá gốc không được để trống")
    @PositiveOrZero(message = "Giá bán mặc định không được âm (giá 0 hợp lệ)")
    private BigDecimal baseSalePrice;

    @Builder.Default
    private String currencyCode = "VND";

    private PricingMode pricingMode;

    private CostPricingMethod costPricingMethod;

    private BigDecimal costPricingValue;

    private BigDecimal roundingIncrement;

    private String status;

    /**
     * Đơn vị bán của giá (Đợt 4). Bỏ trống = đơn vị cơ sở của sản
     * phẩm (tương thích ngược caller cũ); có giá trị phải là đơn vị
     * đã gắn trên sản phẩm.
     */
    private String unitCode;

    /** Alias canonical của merchantProductId (Đợt 4); ưu tiên productId. */
    private String productId;

    /** Bắt buộc khi sửa bản ghi đã có: thiếu 400, lệch 409 (2b). */
    private Long expectedVersion;

    @Size(max = 255, message = "Lý do tối đa 255 ký tự")
    private String reason;

    public String effectiveProductId() {
        return productId != null && !productId.isBlank() ? productId : merchantProductId;
    }
}
