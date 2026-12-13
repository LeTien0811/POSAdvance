package com.posadvance.platform.inventory.internal.stock.dto.response;

import com.posadvance.platform.inventory.api.dto.LotAllocationResultDto;
import lombok.*;

import java.math.BigDecimal;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class LotAllocationPreviewResponse {
    private String merchantProductId;
    private String storeId;
    private BigDecimal requestedQty;
    private BigDecimal totalAllocatedQty;
    private BigDecimal shortageQty;
    private Boolean isFullyAllocated;
    private String pickingPolicy;
    private List<LotAllocationResultDto> allocatedLots;
}
