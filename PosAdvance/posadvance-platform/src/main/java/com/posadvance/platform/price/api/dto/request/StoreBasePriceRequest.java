package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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

    @NotBlank(message = "Mã sản phẩm Merchant (merchantProductId) không được để trống")
    private String merchantProductId;

    @NotNull(message = "Giá gốc Store không được để trống")
    @Positive(message = "Giá bán mặc định phải lớn hơn 0")
    private BigDecimal baseSalePrice;

    @Builder.Default
    private String currencyCode = "VND";

    private String status;
}
