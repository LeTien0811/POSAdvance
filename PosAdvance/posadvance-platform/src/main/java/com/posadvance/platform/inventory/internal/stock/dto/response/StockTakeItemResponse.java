package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTakeItemResponse {

    private String id;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;
    private BigDecimal systemQuantity;
    private BigDecimal actualQuantity;
    private BigDecimal differenceQuantity;
    private String reason;
    private BigDecimal conversionRate;
    private String baseUnitCode;
    private String lotId;
    private String lotCode;
    private LocalDateTime createdAt;
}
