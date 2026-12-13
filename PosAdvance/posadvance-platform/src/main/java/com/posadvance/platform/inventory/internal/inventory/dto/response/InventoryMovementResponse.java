package com.posadvance.platform.inventory.internal.inventory.dto.response;

import com.posadvance.platform.inventory.internal.inventory.enums.MovementType;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryMovementResponse {

    private String id;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String productName;
    private String sku;
    private MovementType movementType;
    private BigDecimal quantityDelta;
    private String sourceType;
    private String sourceId;
    private String sourceLineId;
    private BigDecimal unitCost;
    private LocalDateTime occurredAt;
    private LocalDateTime recordedAt;
    private String createdByMembershipId;
    private String idempotencyKey;
    private String reversalOfMovementId;
}
