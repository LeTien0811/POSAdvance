package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockDailyCloseItemResponse {

    private String id;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;
    private BigDecimal totalSoldQty;
    private Integer movementCount;
    private BigDecimal totalReturnedQty;
    private BigDecimal totalInQty;
    private BigDecimal totalOutQty;
    private BigDecimal netDeltaQty;
    private BigDecimal closingOnHandQty;
    private BigDecimal lotOnHandQty;
    private BigDecimal balanceDiscrepancyQty;
    private BigDecimal lotDiscrepancyQty;
    private LocalDateTime createdAt;
}
