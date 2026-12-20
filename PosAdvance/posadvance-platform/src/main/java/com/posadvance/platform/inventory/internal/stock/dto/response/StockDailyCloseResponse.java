package com.posadvance.platform.inventory.internal.stock.dto.response;

import com.posadvance.platform.inventory.internal.stock.enums.StockDocumentStatus;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class StockDailyCloseResponse {

    private String id;
    private String merchantId;
    private String storeId;
    private LocalDate businessDate;
    private StockDocumentStatus status;
    private BigDecimal totalSaleQuantity;
    private Integer totalMovementCount;
    private LocalDateTime movementWindowStartAt;
    private LocalDateTime movementWindowEndAt;
    private BigDecimal totalInQuantity;
    private BigDecimal totalOutQuantity;
    private BigDecimal netQuantityDelta;
    private Integer discrepancyProductCount;
    private String notes;
    private String createdByMembershipId;
    private String postedByMembershipId;
    private LocalDateTime postedAt;
    private LocalDateTime createdAt;
    private List<StockDailyCloseItemResponse> items;
    private List<String> closedMovementIds;
}
