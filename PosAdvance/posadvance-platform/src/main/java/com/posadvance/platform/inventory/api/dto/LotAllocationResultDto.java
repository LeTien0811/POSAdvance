package com.posadvance.platform.inventory.api.dto;

import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LotAllocationResultDto {
    private String lotId;
    private String lotCode;
    private String merchantProductId;
    private String orderItemId;
    private BigDecimal allocatedQty;
    private BigDecimal unitCost;
    private LocalDateTime expiryAt;
    private String pickingPolicy;
    private String certaintyLevel;
}
