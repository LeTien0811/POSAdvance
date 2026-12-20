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
    // Snapshot don vi + lo (6A-6a); NULL voi dong lich su chua co snapshot.
    private BigDecimal conversionRate;
    private String baseUnitCode;
    private BigDecimal baseQuantity;
    private String lotId;
    private String lotCode;
    private LocalDateTime expiryAt;
    private LocalDateTime createdAt;
}
