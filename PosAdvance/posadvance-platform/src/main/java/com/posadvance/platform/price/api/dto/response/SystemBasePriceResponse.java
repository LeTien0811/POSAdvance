package com.posadvance.platform.price.api.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SystemBasePriceResponse {
    private String id;
    private String productId;
    private BigDecimal baseSalePrice;
    private String currencyCode;
    private String status;
    private String updatedBySystemUserId;
    private LocalDateTime updatedAt;
    private Long version;
}
