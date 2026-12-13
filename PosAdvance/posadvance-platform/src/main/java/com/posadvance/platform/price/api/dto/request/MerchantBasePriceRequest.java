package com.posadvance.platform.price.api.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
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

    @NotBlank(message = "Mã sản phẩm Merchant (merchantProductId) không được để trống")
    private String merchantProductId;

    @NotNull(message = "Giá gốc không được để trống")
    @Positive(message = "Giá bán mặc định phải lớn hơn 0")
    private BigDecimal baseSalePrice;

    @Builder.Default
    private String currencyCode = "VND";

    private PricingMode pricingMode;

    private CostPricingMethod costPricingMethod;

    private BigDecimal costPricingValue;

    private BigDecimal roundingIncrement;

    private String status;
}
