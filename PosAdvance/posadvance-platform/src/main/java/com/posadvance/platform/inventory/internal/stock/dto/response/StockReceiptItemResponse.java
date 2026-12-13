package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockReceiptItemResponse {

    private String id;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;
    private BigDecimal quantityReceived;
    private BigDecimal unitCost;
    private BigDecimal lineTotal;
    private String notes;
    private LocalDateTime createdAt;
}
