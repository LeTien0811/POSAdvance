package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.posadvance.platform.price.internal.enums.CostPricingMethod;
import com.posadvance.platform.price.internal.enums.PricingMode;
import com.posadvance.platform.price.internal.enums.PricingStatus;


@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ScheduledPricingResponse {
    private String id;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String productId;
    private String unitCode;
    private PricingMode pricingMode;
    private BigDecimal baseSalePrice;
    private CostPricingMethod costPricingMethod;
    private BigDecimal costPricingValue;
    private BigDecimal roundingIncrement;
    private LocalDateTime startsAt;
    private LocalDateTime endsAt;
    private PricingStatus status;
    private String createdByMembershipId;
    private String updatedByMembershipId;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Long version;
    /** EXPIRED tính động (ACTIVE + endsAt <= now), không cron (2b). */
    private String displayStatus;
    private Boolean editable;
    private String disabledReason;
}
