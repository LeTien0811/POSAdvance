package com.posadvance.platform.inventory.api.dto;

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
    /** Per-line valuation from the same transaction as the inventory deduction. */
    @Builder.Default
    private List<PosSaleItemCostSnapshot> costSnapshots = List.of();

    /** Lot allocations when products are LOT_TRACKED */
    @Builder.Default
    private List<LotAllocationResultDto> lotAllocations = List.of();
}
