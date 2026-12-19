package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StoreBasePriceResponse {
    private String id;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String productId;
    private String unitCode;
    private BigDecimal baseSalePrice;
    private String currencyCode;
    private String status;
    private String updatedByMembershipId;
    private LocalDateTime updatedAt;
    private Long version;
}
