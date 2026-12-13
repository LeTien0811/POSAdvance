package com.posadvance.platform.inventory.internal.inventory.dto.response;

import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PosSaleDeductResponse {

    private String orderId;
    private String storeId;
    private String status; // SUCCESS, BYPASS_UNTRACKED, IDEMPOTENT_SKIPPED
    private String message;
    private int processedItemsCount;
    private List<String> createdMovementIds;

    @Builder.Default
    private List<com.posadvance.platform.inventory.api.dto.LotAllocationResultDto> lotAllocations = List.of();
}
