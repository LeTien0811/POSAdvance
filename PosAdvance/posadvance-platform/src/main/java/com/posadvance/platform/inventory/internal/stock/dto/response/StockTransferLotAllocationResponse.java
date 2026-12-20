package com.posadvance.platform.inventory.internal.stock.dto.response;

import lombok.*;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockTransferLotAllocationResponse {
    private String id;
    private Integer sequenceNo;
    private String sourceLotId;
    private String sourceLotCode;
    private String destinationLotId;
    private String destinationLotCode;
    private BigDecimal baseQuantity;
    private BigDecimal receivedQuantity;
    private BigDecimal returnedQuantity;
    private BigDecimal inTransitQuantity;
    private BigDecimal unitCost;
    private String pickingPolicy;
}
