package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockLotResponse {
    private String lotId;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String lotCode;
    private String receiptId;
    private String receiptItemId;
    private String supplierName;
    private LocalDateTime receivedAt;
    private LocalDateTime manufacturedAt;
    private LocalDateTime expiryAt;
    private BigDecimal initialQty;
    private BigDecimal unitCost;
    private String status;
    private BigDecimal onHandQty;
    private BigDecimal reservedQty;
    private LocalDateTime createdAt;
    private Long version;
}
