package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreBasePriceRequest {

    @NotBlank(message = "Mã Store không được để trống")
    private String storeId;

        private String merchantProductId;

    @NotNull(message = "Giá gốc Store không được để trống")
    @PositiveOrZero(message = "Giá bán mặc định không được âm (giá 0 hợp lệ)")
    private BigDecimal baseSalePrice;

    @Builder.Default
    private String currencyCode = "VND";

    private String status;

    /** Đơn vị bán của giá (Đợt 4); bỏ trống = đơn vị cơ sở. */
    private String unitCode;

    private String productId;
    private Long expectedVersion;
    @Size(max = 255, message = "Lý do tối đa 255 ký tự")
    private String reason;

    public String effectiveProductId() {
        return productId != null && !productId.isBlank() ? productId : merchantProductId;
    }
}
