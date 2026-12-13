package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import com.posadvance.platform.price.internal.enums.PriceChangeType;
import com.posadvance.platform.price.internal.enums.PriceScope;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PriceHistoryResponse {
    private String id;
    private PriceScope priceScope;
    private String productId;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String sourcePricingId;
    private PriceChangeType changeType;
    private BigDecimal oldPrice;
    private BigDecimal newPrice;
    private String oldConfigSnapshot;
    private String newConfigSnapshot;
    private String sourceMovementId;
    private String sourceHistoryId;
    private String reason;
    private String changedByMembershipId;
    private LocalDateTime effectiveAt;
    private LocalDateTime createdAt;
}
