package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockIssueItemResponse {

    private String id;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;
    private BigDecimal quantityIssued;
    private String reason;
    private BigDecimal conversionRate;
    private String baseUnitCode;
    private BigDecimal baseQuantity;
    private String lotId;
    private String lotCode;
    private LocalDateTime createdAt;
}
