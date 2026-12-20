package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferItemResponse {

    private String id;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;
    private BigDecimal quantity;
    private BigDecimal conversionRate;
    private String baseUnitCode;
    private BigDecimal baseQuantity;
    private String lotId;
    private String lotCode;
    private BigDecimal receivedBaseQuantity;
    private BigDecimal inTransitBaseQuantity;
    private List<StockTransferLotAllocationResponse> lotAllocations;
    private String notes;
    private LocalDateTime createdAt;
}
