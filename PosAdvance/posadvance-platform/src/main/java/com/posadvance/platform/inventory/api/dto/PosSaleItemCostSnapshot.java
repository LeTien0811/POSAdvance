package com.posadvance.platform.inventory.api.dto;

import java.math.BigDecimal;

/**
 * Immutable valuation of one sale line returned by the deduction transaction.
 * unitCost is PER UNIT, copied from the persisted SALE movement for TRACKED lines.
 * UNTRACKED lines explicitly retain the legacy zero/unvalued policy and have no movement.
 * orderItemId may be null for legacy stock-only callers; Order requires its exact line ID.
 */
public record PosSaleItemCostSnapshot(String orderItemId, String merchantProductId,
        BigDecimal quantity, BigDecimal unitCost, boolean tracked, String movementId) {
}
