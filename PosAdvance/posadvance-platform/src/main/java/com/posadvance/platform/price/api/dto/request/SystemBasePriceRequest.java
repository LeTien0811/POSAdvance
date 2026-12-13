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
public class SystemBasePriceRequest {

    @NotBlank(message = "Mã sản phẩm hệ thống (productId) không được để trống")
    private String productId;

    @NotNull(message = "Giá gốc hệ thống không được để trống")
    @Positive(message = "Giá bán mặc định phải lớn hơn 0")
    private BigDecimal baseSalePrice;

    @Builder.Default
    private String currencyCode = "VND";

    private String status;
}
