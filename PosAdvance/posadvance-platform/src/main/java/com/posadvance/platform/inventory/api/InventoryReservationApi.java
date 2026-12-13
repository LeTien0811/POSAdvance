package com.posadvance.platform.inventory.api;

import com.posadvance.platform.inventory.api.dto.InventoryReservationResult;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductRequest;
import com.posadvance.platform.inventory.api.dto.PosSaleDeductResponse;
import com.posadvance.platform.inventory.api.dto.PosSaleRevertRequest;
import com.posadvance.platform.inventory.api.dto.StockDeductCommand;

import java.util.List;

/**
 * Public Contract for Stock Deduction and Inventory Safety.
 * Provides safe in-process FIFO inventory reservation and deduction for Order module.
 */
public interface InventoryReservationApi {

    /**
     * Atomically deduct stock for sales order with idempotency check.
     * Returns per-line unit-cost snapshots from the recorded SALE movements (or
     * explicit zero for UNTRACKED). This is immediate deduction, not a HELD reservation.
     */
    PosSaleDeductResponse deductForSale(PosSaleDeductRequest request);

    /**
     * Compensate / revert stock if payment fails or order is cancelled.
     */
    PosSaleDeductResponse revertSale(PosSaleRevertRequest request);

    /**
     * Internal command adapter for stock deduction.
     */
    InventoryReservationResult deductForSale(List<StockDeductCommand> items);

    /**
     * Internal command adapter for reverting stock reservation.
     */
    void revertSale(String reservationId);
}
