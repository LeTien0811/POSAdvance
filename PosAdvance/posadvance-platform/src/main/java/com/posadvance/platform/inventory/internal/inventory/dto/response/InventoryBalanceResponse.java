package com.posadvance.platform.inventory.internal.inventory.dto.response;

import com.posadvance.platform.product.api.enums.InventoryTrackingMode;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InventoryBalanceResponse {

    private String id;
    private String merchantId;
    private String storeId;
    private String merchantProductId;
    private String productName;
    private String sku;
    private String unitCode;
    private BigDecimal onHandQty;
    private BigDecimal averageUnitCost;
    private InventoryTrackingMode trackingMode;
    private Long version;
    private LocalDateTime updatedAt;
}
