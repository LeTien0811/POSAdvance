package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MerchantBasePriceResponse {
    private String id;
    private String merchantId;
    private String merchantProductId;
    private String productId;
    private String unitCode;
    private BigDecimal baseSalePrice;
    private String currencyCode;
    private PricingMode pricingMode;
    private CostPricingMethod costPricingMethod;
    private BigDecimal costPricingValue;
    private BigDecimal roundingIncrement;
    private String status;
    private String updatedByMembershipId;
    private LocalDateTime updatedAt;
    private Long version;
}
